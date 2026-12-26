package com.lechixy.lyri.data.timing

/** When a line begins, or with [isLine] false when the words end and only music plays. */
data class TimingMark(val atMs: Long, val isLine: Boolean = true)

/** Lyrics that the user is giving their times, line by line as the song plays. */
data class TimingDraft(val lines: List<String>, val marks: List<TimingMark> = emptyList()) {
    /** The line that begins with the next tap; the number of lines when all have their time. */
    val next: Int = marks.count { it.isLine }
    val finished get() = next == lines.size

    /** Whether the song is at a place that already has its times, as after a jump back. */
    fun isBehind(positionMs: Long) = !finished && marks.isNotEmpty() && positionMs < marks.last().atMs - PLAYER_WOBBLE_MS

    /** The next line begins at [positionMs]. */
    fun line(positionMs: Long) = if (finished) this else copy(marks = marks + TimingMark(after(positionMs)))

    /** The words end at [positionMs]. There is nothing to end before the first line or twice. */
    fun pause(positionMs: Long) = if (marks.lastOrNull()?.isLine != true) this else copy(marks = marks + TimingMark(after(positionMs), false))

    fun undo() = copy(marks = marks.dropLast(1))

    /** Where the song should go on after [undo]: a little before the mark that went, but not before the one that stays. */
    fun undoPosition(): Long = maxOf((marks.lastOrNull()?.atMs ?: 0) - UNDO_LEAD_MS, marks.getOrNull(marks.size - 2)?.atMs ?: 0)

    /** Forgets every time after [positionMs]. */
    fun from(positionMs: Long) = copy(marks = marks.takeWhile { it.atMs <= positionMs })

    /** When [line] begins, once it is known. */
    fun startOf(line: Int): Long? = marks.filter { it.isLine }.getOrNull(line)?.atMs

    /** Two marks never share a time, not even when the player's clock steps back a little. */
    private fun after(positionMs: Long) = maxOf(positionMs, (marks.lastOrNull()?.atMs ?: -MARK_STEP_MS) + MARK_STEP_MS)

    /** The lyrics as LRC. */
    fun toLrc(): String {
        var line = 0
        return marks.joinToString("\n") { mark -> stamp(mark.atMs) + if (mark.isLine) lines[line++] else "" }
    }

    companion object {
        /** Players report their position now and then, and may correct it by this much. */
        private const val PLAYER_WOBBLE_MS = 700L
        private const val UNDO_LEAD_MS = 3_000L
        /** The smallest step that LRC can write. */
        private const val MARK_STEP_MS = 10L
        private val heading = Regex("""^\[[^\]]*]$""")

        /** The lines of [text] that are sung: neither empty ones nor headings like "[Chorus]". */
        fun of(text: String) = TimingDraft(text.lines().map(String::trim).filter { it.isNotEmpty() && !heading.matches(it) })

        private fun stamp(ms: Long) = "[%02d:%02d.%02d]".format(java.util.Locale.ROOT, ms / 60_000, ms / 1_000 % 60, ms / 10 % 100)
    }
}
