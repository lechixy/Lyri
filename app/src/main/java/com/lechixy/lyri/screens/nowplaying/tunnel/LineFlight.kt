package com.lechixy.lyri.screens.nowplaying.tunnel

import com.lechixy.lyri.data.tunnel.TunnelUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** A word starts to appear this long before it is sung, and takes this long to arrive. */
private const val EARLY_MS = 70L
private const val ARRIVE_MS = 240.0
/** How long a finished line takes to come past the reader and fade. */
private const val LEAVE_MS = 360.0
/** A line stays this long when nothing follows it soon, and the last one of a song a little less, as the credits come. */
private const val STAY_MS = 1_500L
private const val LAST_STAY_MS = 400L
/** Lines that are sung together for longer than this stand on the screen together. */
private const val TOGETHER_MS = 500L
/** The words of a line are laid out this long before it starts. */
private const val PREPARE_MS = 600L
/** The share of the stage that a line may fill. */
private const val MAX_WIDTH = 0.86
private const val MAX_HEIGHT = 0.78
private const val SMALLEST = 0.25
/** The space between words, as a share of their height. */
private const val WORD_SPACE = 0.22
/** How much closer a line has come when it is over. */
private const val PUSH_IN = 0.05

/**
 * Builds up one line at a time in the middle of the stage, as edited videos do: each word pops into its place as it is sung,
 * until the line is whole and makes way for the next. The [units] come from `lineUnits`.
 */
class LineFlight(units: List<TunnelUnit>, from: TunnelFlight? = null) : TunnelFlight(units, from) {
    /** One line, or two that are sung together; [rows] are its units by line and voice, as they are read. */
    private class Verse(val rows: List<List<Int>>, val startMs: Long, val leaveMs: Long) {
        val all = rows.flatten().toSet()
    }

    private class Spot(val index: Int, val x: Double, val y: Double)
    /** A verse on a stage of a certain size: its words' places around the middle, and how much smaller they are drawn. */
    private class Layout(val width: Double, val height: Double, val spots: List<Spot>, val scale: Double)

    private val verses: List<Verse> = verses()
    private val layouts = HashMap<Verse, Layout>()

    override var kept: Set<Int> = emptySet(); private set

    private fun verses(): List<Verse> {
        val lines = units.indices.groupBy { units[it].line }.toSortedMap().values
        val together = ArrayList<MutableList<List<Int>>>()
        fun end(lines: List<List<Int>>) = lines.maxOf { line -> line.maxOf { units[it].endMs } }
        for (line in lines) {
            val previous = together.lastOrNull()
            if (previous != null && previous.size == 1 && line.minOf { units[it].startMs } < end(previous) - TOGETHER_MS) previous += line
            else together += mutableListOf(line)
        }
        return together.mapIndexed { index, verse ->
            val next = together.getOrNull(index + 1)?.minOf { line -> line.minOf { units[it].startMs } }
            val end = end(verse)
            val leave = when {
                next == null -> end + LAST_STAY_MS
                next - end > STAY_MS + LEAVE_MS -> end + STAY_MS
                else -> next - EARLY_MS
            }
            Verse(
                // The backing vocals stand under their line.
                verse.flatMap { line -> line.partition { !units[it].backing }.toList() }.filter { it.isNotEmpty() },
                verse.minOf { line -> line.minOf { units[it].startMs } }, leave,
            )
        }
    }

    override fun place(now: Long, dt: Double, width: Double, height: Double, reduceMotion: Boolean, sizeOf: (Int) -> UnitSize): List<Placement> {
        val near = verses.filter { it.startMs - PREPARE_MS <= now && now < it.leaveMs + LEAVE_MS }
        kept = near.flatMapTo(HashSet()) { it.all }
        layouts.keys.retainAll(near.toSet())
        return near.flatMap { verse ->
            val layout = layouts[verse]?.takeIf { it.width == width && it.height == height } ?: layOut(verse, width, height, sizeOf).also { layouts[verse] = it }
            show(verse, layout, now, width, height, reduceMotion, sizeOf)
        }
    }

    private fun show(verse: Verse, layout: Layout, now: Long, width: Double, height: Double, reduceMotion: Boolean, sizeOf: (Int) -> UnitSize): List<Placement> {
        val past = ((now - verse.leaveMs) / LEAVE_MS).coerceIn(0.0, 1.0)
        val sung = ((now - verse.startMs).toDouble() / max(1L, verse.leaveMs - verse.startMs)).coerceIn(0.0, 1.0)
        val zoom = if (reduceMotion) 1.0 else 1 + PUSH_IN * sung + 0.4 * past * past
        val gone = 1 - smoothstep(0.0, 0.7, past)
        return layout.spots.mapNotNull { spot ->
            val unit = units[spot.index]
            val arrived = ((now - unit.startMs + EARLY_MS) / ARRIVE_MS).coerceIn(0.0, 1.0)
            val alpha = smoothstep(0.0, 0.6, arrived) * gone * if (unit.backing) 0.8 else 1.0
            if (alpha <= 0.01) return@mapNotNull null
            val size = sizeOf(spot.index)
            val rest = if (reduceMotion) 0.0 else 1 - arrived
            val scale = layout.scale * zoom * if (reduceMotion) 1.0 else popped(arrived)
            Placement(spot.index, unit).also {
                it.scale = scale
                it.alpha = alpha
                it.blur = if (reduceMotion) 0.0 else (5 * rest * rest + 10 * past.pow(1.5)).let { blur -> if (blur > 0.25) blur else 0.0 }
                it.place(
                    width / 2 - viewX * 0.4 + spot.x * zoom,
                    height / 2 - viewY * 0.4 + (spot.y + size.height * layout.scale * 0.2 * rest * rest) * zoom,
                    size.width * scale, size.height * scale,
                )
            }
        }
    }

    /** From four fifths to full size, going a little past it. */
    private fun popped(t: Double): Double {
        val back = t - 1
        return 0.8 + 0.2 * (1 + 2.7 * back.pow(3) + 1.7 * back.pow(2))
    }

    /** Breaks the verse into rows of about the same width and makes it small enough for the stage. */
    private fun layOut(verse: Verse, width: Double, height: Double, sizeOf: (Int) -> UnitSize): Layout {
        val sizes = verse.all.associateWith(sizeOf)
        fun gap(index: Int, scale: Double) = if (units[index].glued) 0.0 else sizes.getValue(index).height * WORD_SPACE * scale
        fun rowWidth(row: List<Int>, scale: Double) = row.withIndex().sumOf { (at, index) -> sizes.getValue(index).width * scale + if (at > 0) gap(index, scale) else 0.0 }
        fun broken(words: List<Int>, room: Double, scale: Double): List<List<Int>> {
            val rows = ArrayList<MutableList<Int>>()
            for (index in words) {
                val row = rows.lastOrNull()
                if (row != null && rowWidth(row + index, scale) <= room) row += index else rows += mutableListOf(index)
            }
            return rows
        }
        /** As few rows as fit, but no word left alone on the last one while the others are full. */
        fun balanced(words: List<Int>, scale: Double): List<List<Int>> {
            val full = broken(words, width * MAX_WIDTH, scale)
            var low = 0.0
            var high = width * MAX_WIDTH
            repeat(8) {
                val middle = (low + high) / 2
                if (broken(words, middle, scale).size > full.size) low = middle else high = middle
            }
            return broken(words, high, scale)
        }

        val widest = sizes.values.maxOf { it.width }
        var scale = min(1.0, width * MAX_WIDTH / max(1.0, widest))
        var rows = verse.rows.flatMap { balanced(it, scale) }
        fun tall(scale: Double) = rows.sumOf { row -> row.maxOf { sizes.getValue(it).height } } * scale
        while (tall(scale) > height * MAX_HEIGHT && scale > SMALLEST) {
            scale *= 0.92
            rows = verse.rows.flatMap { balanced(it, scale) }
        }

        val spots = ArrayList<Spot>()
        var top = -tall(scale) / 2
        for (row in rows) {
            val high = row.maxOf { sizes.getValue(it).height } * scale
            var left = -rowWidth(row, scale) / 2
            row.forEachIndexed { at, index ->
                if (at > 0) left += gap(index, scale)
                val wide = sizes.getValue(index).width * scale
                spots += Spot(index, left + wide / 2, top + high / 2)
                left += wide
            }
            top += high
        }
        return Layout(width, height, spots, scale)
    }
}
