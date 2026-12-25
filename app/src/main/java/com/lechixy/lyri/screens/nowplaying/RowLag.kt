package com.lechixy.lyri.screens.nowplaying

import kotlin.math.abs
import kotlin.math.min

/*
 * Port of lechixynext `src/components/activity/rowLag.ts`: the accordion follow of the list. When the list scrolls to the
 * next line, each row trails the scroll a little and springs back, rows lower in the view trailing further and settling
 * later, so the lines below the sung one close up one after another.
 */

/** How much of each scroll step the row at the bottom of the view skips; the row at the top skips none. */
private const val TRAIL = 0.9f
/** The furthest a row trails, as a share of the view's height. */
private const val MOST_SHARE = 0.28f
private const val STIFFNESS = 210f
private const val DAMPING = 22f
/** Lower rows keep the damping ratio at a natural frequency lower by up to this share. */
private const val STAGGER = 0.35f
/** A row this close to its place, moving this slowly, is at rest. */
private const val REST_PX = 0.05f
private const val REST_SPEED = 2f

class RowLag {
    private class Drift(var position: Float, var velocity: Float, var along: Float)

    private val drifts = HashMap<Int, Drift>()

    val resting: Boolean get() = drifts.isEmpty()

    /** How far row [index] is from its place, in pixels. */
    fun offset(index: Int): Float = drifts[index]?.position ?: 0f

    /** Trails [rows] (index to top edge in the view) behind a scroll by [step] pixels (positive: scrolling down). */
    fun drag(viewHeight: Int, rows: List<Pair<Int, Int>>, step: Float) {
        if (step == 0f || viewHeight <= 0) return
        val most = viewHeight * MOST_SHARE
        for ((index, top) in rows) {
            val down = (top.toFloat() / viewHeight).coerceIn(0f, 1f)
            val along = if (step > 0) down else 1 - down
            val drift = drifts.getOrPut(index) { Drift(0f, 0f, along) }
            drift.along = along
            drift.position = (drift.position + step * TRAIL * along).coerceIn(-most, most)
        }
    }

    /** Springs every trailing row [dtMs] toward its place. */
    fun step(dtMs: Float) {
        if (drifts.isEmpty()) return
        var remaining = min(64f, dtMs) / 1000f
        // Small fixed steps keep the spring stable on a slow frame.
        while (remaining > 0) {
            val h = min(remaining, 1f / 120f)
            remaining -= h
            for (drift in drifts.values) {
                val frequency = 1 - STAGGER * drift.along
                drift.velocity += (-STIFFNESS * frequency * frequency * drift.position - DAMPING * frequency * drift.velocity) * h
                drift.position += drift.velocity * h
            }
        }
        drifts.values.removeAll { abs(it.position) < REST_PX && abs(it.velocity) < REST_SPEED }
    }

    /** Puts every row back in place at once, as after a jump. */
    fun reset() = drifts.clear()
}
