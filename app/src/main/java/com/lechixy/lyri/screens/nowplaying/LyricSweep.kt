package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.lyrics.LyricWord
import kotlin.math.max

/*
 * Port of lechixynext `src/components/activity/lyricSweep.ts`: the karaoke fill of a sung line, one front that moves across
 * the whole line along a smooth curve through the start and end of every word, with a wide soft edge.
 */

/** How wide the soft edge of the fill is, relative to the line's font size. */
const val SOFT_EDGE_EM = 1.1f

/** One run of [words] (a line, or the backing vocals under it) filled by one front; [widths] are the words' drawn widths. */
class LyricSweep(words: List<LyricWord>, private val widths: FloatArray, private val soft: Float) {
    private val lefts = FloatArray(widths.size)
    private val times = ArrayList<Double>()
    private val reaches = ArrayList<Double>()
    private val total: Double

    init {
        var x = 0.0
        words.forEachIndexed { index, word ->
            lefts[index] = x.toFloat()
            addKey(word.startMs.toDouble(), x)
            addKey(word.startMs + max(1.0, (word.endMs - word.startMs).toDouble()), x + widths[index])
            x += widths[index]
        }
        total = x
    }

    private fun addKey(time: Double, reach: Double) {
        if (times.isNotEmpty() && time <= times.last()) reaches[reaches.lastIndex] = max(reaches.last(), reach)
        else {
            reaches += max(reach, reaches.lastOrNull() ?: 0.0)
            times += time
        }
    }

    /** Where the front is at [ms], in pixels from the strip's start. */
    internal fun curve(ms: Long): Double = if (times.size < 2) 0.0 else monotone(ms.toDouble())

    /**
     * The front at [ms], stretched so the soft edge starts wholly before the first letter and ends wholly after the last:
     * an unsung line is all unlit, a finished one all lit.
     */
    fun front(ms: Long): Float = if (total <= 0) 0f else (curve(ms) * (total + soft) / total).toFloat()

    /** How far a front has reached into word [index]: from -soft (untouched) to its width + 2 soft (fully lit). */
    fun reach(index: Int, front: Float): Float = (front - lefts[index]).coerceIn(-soft, widths[index] + soft * 2)

    /**
     * A monotone cubic through the keys (Fritsch–Carlson tangents): it passes through every key, never overshoots and has no
     * corners, so the fill neither surges nor stalls where one word meets the next.
     */
    private fun monotone(at: Double): Double {
        if (at <= times.first()) return 0.0
        if (at >= times.last()) return reaches.last()
        var index = 0
        while (index < times.size - 2 && at >= times[index + 1]) index++
        fun width(i: Int) = times[i + 1] - times[i]
        fun slope(i: Int) = (reaches[i + 1] - reaches[i]) / max(1e-6, width(i))
        fun tangent(i: Int): Double {
            if (i <= 0 || i >= times.size - 1) return 0.0
            val before = slope(i - 1)
            val after = slope(i)
            if (before <= 0 || after <= 0) return 0.0
            val w1 = 2 * width(i) + width(i - 1)
            val w2 = width(i) + 2 * width(i - 1)
            return (w1 + w2) / (w1 / before + w2 / after)
        }
        val h = max(1e-6, width(index))
        val s = ((at - times[index]) / h).coerceIn(0.0, 1.0)
        val s2 = s * s
        val s3 = s2 * s
        return (2 * s3 - 3 * s2 + 1) * reaches[index] + (s3 - 2 * s2 + s) * h * tangent(index) +
            (-2 * s3 + 3 * s2) * reaches[index + 1] + (s3 - s2) * h * tangent(index + 1)
    }
}
