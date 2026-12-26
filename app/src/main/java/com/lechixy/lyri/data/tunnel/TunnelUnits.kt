package com.lechixy.lyri.data.tunnel

import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.lyricPieces
import com.lechixy.lyri.data.emphasis.prepare
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricWord
import com.lechixy.lyri.data.lyrics.WordAccents
import com.lechixy.lyri.data.lyrics.splitBackingVocals
import com.lechixy.lyri.data.lyrics.wordAccents
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Port of `tunnelUnits` in lechixynext `src/components/activity/TunnelLyrics.tsx`: what flies through the tunnel view,
 * where, and by which route. Placement uses the site's own seeded numbers, so a song looks the same in both.
 */

/** A unit's own route: a swing in from a random side, and a drift and turn in a random direction on its way out. */
data class Route(val curveX: Double, val curveY: Double, val exitX: Double, val exitY: Double, val spin: Double)

/**
 * A single word, a few quick ones, or a whole themed phrase so its effect plays as one. [x] and [y] are its offset from the
 * tunnel's axis as fractions of the stage. A [backing] unit was sung in brackets; [partner] is the index of the lead it is
 * drawn under. [cue] is set for themed units and covers all of [text]. For [lineUnits], [line] is the lyric line it belongs to,
 * and a [glued] unit follows the one before it without a space.
 */
data class TunnelUnit(
    val text: String,
    val words: List<LyricWord>,
    val accents: WordAccents,
    val cue: Cue?,
    val backing: Boolean,
    val startMs: Long,
    val endMs: Long,
    val x: Double = 0.0,
    val y: Double = 0.0,
    val route: Route = Route(0.0, 0.0, 0.0, 0.0, 0.0),
    val partner: Int? = null,
    val line: Int = 0,
    val glued: Boolean = false,
)

/** The site's repeatable random numbers in [0, 1). */
internal fun seeded(seed: Int): () -> Double {
    var value = seed
    return {
        value += 0x6d2b79f5
        var t = value
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        ((t xor (t ushr 14)).toLong() and 0xffffffffL) / 4294967296.0
    }
}

/** An unknown end (the last line of a song without a length) counts as this long. */
private const val OPEN_LINE_MS = 4_000L

private val spacedParts = Regex("\\S+\\s*")

/** Word timing for a line; without it, the line's time is shared out over its words by length. */
private fun timedWords(line: LyricLine, next: LyricLine?): List<LyricWord> {
    line.words?.takeIf { it.isNotEmpty() }?.let { return it }
    val end = minOf(line.endMs, next?.startMs ?: line.endMs, if (line.endMs == Long.MAX_VALUE) line.startMs + OPEN_LINE_MS else Long.MAX_VALUE)
    val lineEnd = maxOf(line.startMs + 200, end)
    val parts = spacedParts.findAll(line.text).map { it.value }.toList()
    val letters = parts.sumOf { it.length }
    var cursor = line.startMs.toDouble()
    return parts.map { part ->
        val start = cursor
        cursor += (lineEnd - line.startMs).toDouble() * part.length / letters
        LyricWord(part, Math.round(start), Math.round(cursor))
    }
}

/** Fast words are grouped until a unit is on screen at least this long, so quick passages don't pile up. */
private const val MIN_UNIT_MS = 380
private const val MAX_UNIT_WORDS = 3
private const val MAX_UNIT_CHARS = 14
/** A chunk spanning less than this may grow to the larger limits below. */
private const val CRUSHED_SPAN_MS = 260
/** A themed word shorter than this shows as a plain one: its effect has no time to play. */
private const val MIN_THEMED_MS = 250
/** A unit shorter than this joins the one before it when it can. */
private const val MIN_STANDALONE_MS = 250
private const val MAX_CRUSHED_WORDS = 5
private const val MAX_CRUSHED_CHARS = 22
/** Backing vocals under a lead join into phrases up to this size. */
private const val MAX_PHRASE_WORDS = 6
private const val MAX_PHRASE_CHARS = 28
/** How far under its lead word a backing vocal sits, and how far lower a line of only backing vocals runs. */
private const val BACKING_DROP = 0.17
private const val BACKING_ONLY_DROP = 0.1
/** Horizontal distance between backing units that share a lead word (fraction of the width). */
private const val BACKING_SPACING = 0.26

private val spoken = Regex("[\\p{L}\\p{N}]")
private val number = Regex("\\p{N}")
private val punctuation = Regex("\\p{P}")
private val leadingMarks = Regex("^[\\s\\p{P}]+")
private val trailingMarks = Regex("[\\s\\p{P}]+$")
private val notClosing = Regex("[^?!]")
private val joiningMarks = Regex("['’‘\\-‐]")
private val trailingSpace = Regex("\\s$")
private val clauseEnd = Regex("[,;:]\\s*$")
private val capitalised = Regex("^\\P{L}*\\p{Lu}")

private fun List<LyricWord>.text() = joinToString("") { it.text }
private fun List<LyricWord>.span() = last().endMs - first().startMs

/** Joins timing tokens into words: some lyrics time syllables, which have no space between them. */
private fun joinedWords(tokens: List<LyricWord>): List<List<LyricWord>> {
    val groups = ArrayList<List<LyricWord>>()
    var current = ArrayList<LyricWord>()
    for (token in tokens) {
        current += token
        if (trailingSpace.containsMatchIn(token.text)) {
            groups += current
            current = ArrayList()
        }
    }
    if (current.isNotEmpty()) groups += current
    return groups
}

/** The [joinedWords] that are sung. One with no letters or digits ("-", "—", "...", a lone quote) would fly past as a unit of its own. */
private fun spokenWords(tokens: List<LyricWord>): List<List<LyricWord>> =
    joinedWords(tokens).filter { group -> group.any { spoken.containsMatchIn(it.text) } }

/**
 * Drops the punctuation a word in the tunnel doesn't need: commas, dashes, dots and quotes. Kept: "?" and "!", an apostrophe
 * or hyphen inside a word ("Ankara'ya", "la-la"), and marks between digits ("3,5").
 */
private fun withoutMarks(text: String): String = punctuation.replace(text) { match ->
    val mark = match.value
    val before = text.getOrNull(match.range.first - 1)?.toString().orEmpty()
    val after = text.getOrNull(match.range.first + 1)?.toString().orEmpty()
    when {
        mark == "?" || mark == "!" -> mark
        joiningMarks.matches(mark) && spoken.containsMatchIn(before) && spoken.containsMatchIn(after) -> mark
        number.containsMatchIn(before) && number.containsMatchIn(after) -> mark
        else -> ""
    }
}

/** Cleans a unit's punctuation and its edges: "Bir, bir," shows as "Bir bir". A closing "?" or "!" stays. */
private fun trimUnitEdges(tokens: List<LyricWord>): List<LyricWord> {
    val trimmed = tokens.mapTo(ArrayDeque()) { it.copy(text = withoutMarks(it.text)) }
    while (trimmed.isNotEmpty()) {
        val text = trimmed.first().text.replace(leadingMarks, "")
        trimmed[0] = trimmed.first().copy(text = text)
        if (text.isNotEmpty()) break
        trimmed.removeFirst()
    }
    while (trimmed.isNotEmpty()) {
        val text = trailingMarks.replace(trimmed.last().text) { it.value.replace(notClosing, "") }
        trimmed[trimmed.lastIndex] = trimmed.last().copy(text = text)
        if (text.isNotEmpty()) break
        trimmed.removeLast()
    }
    return trimmed
}

private fun route(random: () -> Double): Route {
    val inAngle = random() * PI * 2
    val inReach = 0.12 + random() * 0.3
    val outAngle = random() * PI * 2
    val outReach = 0.08 + random() * 0.22
    return Route(cos(inAngle) * inReach, sin(inAngle) * inReach * 0.7, cos(outAngle) * outReach, sin(outAngle) * outReach * 0.7, (random() - 0.5) * 24)
}

/** The time between two units: zero when they overlap. */
private fun timeApart(a: TunnelUnit, b: TunnelUnit): Long = maxOf(0, a.startMs - b.endMs, b.startMs - a.endMs)

/**
 * One voice of a line (the lead, or the bracketed backing vocals) as units, still without positions. [phrase] keeps words
 * together as whole phrases whatever their pace: backing vocals sung under a lead show as one line under it.
 */
private fun LyricEmphasis.layerUnits(line: LyricLine, backing: Boolean, phrase: Boolean): List<TunnelUnit> {
    val accents = wordAccents(line.words.orEmpty())
    val cues = prepare(line)
    val units = ArrayList<TunnelUnit>()
    // Plain words wait here until a themed unit or the line's end, so a short themed word can join the words around it.
    val pending = ArrayList<LyricWord>()

    fun flushPlain() {
        val chunks = ArrayList<List<LyricWord>>()
        var chunk = ArrayList<LyricWord>()
        var chunkWords = 0
        for (word in spokenWords(pending)) {
            val length = word.text().trim().length
            val span = if (chunk.isNotEmpty()) chunk.span() else 0
            val quick = chunk.isNotEmpty() && (phrase || span < MIN_UNIT_MS)
            // Some lyrics squeeze words into a few dozen ms each; such a run may join a bigger unit.
            val crushed = quick && span < CRUSHED_SPAN_MS
            val maxWords = if (phrase) MAX_PHRASE_WORDS else if (crushed) MAX_CRUSHED_WORDS else MAX_UNIT_WORDS
            val maxChars = if (phrase) MAX_PHRASE_CHARS else if (crushed) MAX_CRUSHED_CHARS else MAX_UNIT_CHARS
            // A comma before a capitalised word starts a new clause: don't join across it.
            val newClause = chunk.isNotEmpty() && clauseEnd.containsMatchIn(chunk.last().text) && capitalised.containsMatchIn(word.text())
            if (chunk.isNotEmpty() && (newClause || !(quick && chunkWords < maxWords && chunk.text().trim().length + 1 + length <= maxChars))) {
                chunks += chunk
                chunk = ArrayList()
                chunkWords = 0
            }
            chunk += word
            chunkWords++
        }
        if (chunk.isNotEmpty()) chunks += chunk
        // A word left alone and sung very briefly goes with the words before it instead of flashing past by itself.
        val merged = ArrayList<List<LyricWord>>()
        for (current in chunks) {
            val previous = merged.lastOrNull()
            if (previous != null && current.span() < MIN_STANDALONE_MS && (previous + current).text().trim().length <= MAX_CRUSHED_CHARS) {
                merged[merged.lastIndex] = previous + current
            } else merged += current
        }
        for (tokens in merged) {
            val trimmed = trimUnitEdges(tokens)
            val text = trimmed.text()
            if (spoken.containsMatchIn(text)) units += TunnelUnit(text, trimmed, accents, null, backing, trimmed.first().startMs, trimmed.last().endMs)
        }
        pending.clear()
    }

    for (piece in lyricPieces(line, cues)) {
        val words = piece.words.orEmpty()
        if (piece.cue != null) {
            val themed = trimUnitEdges(words)
            // A themed word sung too briefly to show its effect travels as a plain word.
            if (themed.isNotEmpty() && themed.span() >= MIN_THEMED_MS) {
                flushPlain()
                val text = themed.text()
                val cue = cues[piece.cue].copy(start = 0, end = text.length)
                units += TunnelUnit(text, themed, accents, cue, backing, themed.first().startMs, themed.last().endMs)
                continue
            }
        }
        pending += words
    }
    flushPlain()
    return units
}

/** The units of a song's [lines], in singing order. */
fun LyricEmphasis.tunnelUnits(lines: List<LyricLine>): List<TunnelUnit> {
    val units = ArrayList<TunnelUnit>()
    lines.forEachIndexed { lineIndex, source ->
        val layers = splitBackingVocals(source.copy(words = timedWords(source, lines.getOrNull(lineIndex + 1))))
        val lead = layers.lead?.let { layerUnits(it, backing = false, phrase = false) }.orEmpty()
        val backing = layers.backing?.let { layerUnits(it, backing = true, phrase = lead.isNotEmpty()) }.orEmpty()

        // Organic staggering: the first word of a line starts near the axis and the rest alternate sides, so the words
        // waiting behind stay readable. Lines lean above and below the axis in turn.
        val random = seeded(lineIndex * 7919 + 17)
        var side = if (random() < 0.5) -1 else 1
        val lineY = (if (lineIndex % 2 != 0) 0.06 else -0.06) + (random() - 0.5) * 0.06
        val leads = lead.ifEmpty { backing }.mapIndexed { index, unit ->
            // Mostly alternating sides, but now and then two words in a row lean the same way.
            if (index > 0 && random() < 0.72) side = -side
            val spread = if (index == 0) 0.05 else 0.07 + random() * 0.15
            val x = side * spread * (0.6 + random() * 0.4)
            val y = lineY + (random() - 0.5) * 0.14 + if (lead.isNotEmpty()) 0.0 else BACKING_ONLY_DROP
            unit.copy(x = x, y = y, route = route(random))
        }

        // Backing vocals sung with a lead sit right under the lead word closest in time and stay until it is sung, so the
        // two voices are on screen together. Several backing units under one lead word stand side by side.
        val placed = leads.mapTo(ArrayList()) { it to -1 } // each unit with the index of its lead in `leads`
        if (lead.isNotEmpty()) {
            val partners = backing.map { unit -> leads.indices.reduce { best, candidate -> if (timeApart(leads[candidate], unit) < timeApart(leads[best], unit)) candidate else best } }
            backing.forEachIndexed { index, unit ->
                val partner = leads[partners[index]]
                val siblings = partners.count { it == partners[index] }
                val order = partners.take(index).count { it == partners[index] }
                // It shares its lead's route, so the two travel together and never cross.
                placed += unit.copy(
                    endMs = maxOf(unit.endMs, partner.endMs),
                    x = partner.x + (order - (siblings - 1) / 2.0) * BACKING_SPACING,
                    y = partner.y + BACKING_DROP,
                    route = partner.route,
                ) to partners[index]
            }
        }
        val sorted = placed.withIndex().sortedBy { it.value.first.startMs }
        val base = units.size
        val positionOfLead = sorted.withIndex().filter { it.value.index < leads.size }.associate { it.value.index to base + it.index }
        sorted.mapTo(units) { (_, entry) -> entry.first.copy(partner = positionOfLead[entry.second]) }
    }
    return units
}

/** Scripts written without spaces: each timed part of theirs is a word of its own. */
private val unspacedScript = Regex("[\u3040-\u30ff\u3400-\u9fff]")

/**
 * The units of a song's [lines] for the view that builds up whole lines: every word on its own, or a themed phrase, sorted
 * by when it is sung. Those of one line and voice are in the order they are read.
 */
fun LyricEmphasis.lineUnits(lines: List<LyricLine>): List<TunnelUnit> = lines.flatMapIndexed { lineIndex, source ->
    val layers = splitBackingVocals(source.copy(words = timedWords(source, lines.getOrNull(lineIndex + 1))))
    val units = ArrayList<TunnelUnit>()
    for ((line, backing) in listOfNotNull(layers.lead?.let { it to false }, layers.backing?.let { it to true })) {
        val accents = wordAccents(line.words.orEmpty())
        val cues = prepare(line)
        var spaced = true
        fun add(tokens: List<LyricWord>, cue: Cue?) {
            val glued = !spaced
            spaced = trailingSpace.containsMatchIn(tokens.last().text)
            val trimmed = trimUnitEdges(tokens)
            val text = trimmed.text()
            if (spoken.containsMatchIn(text)) units += TunnelUnit(
                text, trimmed, accents, cue?.copy(start = 0, end = text.length), backing, trimmed.first().startMs, trimmed.last().endMs, line = lineIndex, glued = glued,
            )
        }
        for (piece in lyricPieces(line, cues)) {
            val words = piece.words?.takeIf { it.isNotEmpty() } ?: continue
            // A themed word sung too briefly to show its effect is a plain word.
            if (piece.cue != null && words.span() >= MIN_THEMED_MS) add(words, cues[piece.cue])
            else for (word in joinedWords(words)) {
                if (word.any { unspacedScript.containsMatchIn(it.text) }) word.forEach { add(listOf(it), null) } else add(word, null)
            }
        }
    }
    units
}.sortedBy { it.startMs }
