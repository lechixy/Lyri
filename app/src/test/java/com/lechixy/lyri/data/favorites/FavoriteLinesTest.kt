package com.lechixy.lyri.data.favorites

import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.screens.nowplaying.LinePicks
import com.lechixy.lyri.screens.nowplaying.MOST_PICKED
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class FavoriteLinesTest {
    private class FakeDao : FavoriteLineDao {
        val lines = MutableStateFlow(emptyList<FavoriteLine>())
        override fun all(): Flow<List<FavoriteLine>> = lines
        override suspend fun put(lines: List<FavoriteLine>) { this.lines.value = this.lines.value.filter { old -> lines.none { it.id == old.id } } + lines }
        override suspend fun delete(title: String, artist: String, text: String) { lines.value = lines.value.filter { it.id != FavoriteId(title, artist, text) } }
    }

    private fun line(text: String, savedAt: Long = 0) = FavoriteLine("T", "A", text, savedAt, 0, 0, 0)

    @Test fun aSecondTapTakesItOut() = runTest {
        val favorites = FavoriteLines(FakeDao())
        favorites.toggle(line("a", 1))
        assertEquals(listOf("a"), favorites.all.first().map { it.text })
        favorites.toggle(line("a", 2))
        assertEquals(emptyList<FavoriteLine>(), favorites.all.first())
    }

    @Test fun eachLineHasItsDay() {
        val lines = listOf(line("c", 3), line("a", 1), line("b", 2))
        assertEquals(listOf("a", "b", "c", "a"), (0L..3L).map { lines.ofDay(it)?.text })
        assertEquals("c", lines.ofDay(-1)?.text)
        assertNull(emptyList<FavoriteLine>().ofDay(5))
    }

    @Test fun onlySoManyLinesArePickedAndInTheirOrder() {
        val rows = (0..6).map { LyricRow.Line(LyricLine("$it", it * 10L, it * 10L + 9), it * 10L + 9) }
        val picks = LinePicks()
        listOf(5, 1, 3, 0, 2).forEach(picks::toggle)
        assertEquals(MOST_PICKED, picks.rows.size)
        assertEquals(listOf("0", "1", "3", "5"), picks.lines(rows).map { it.line.text })
        picks.toggle(3)
        picks.toggle(2)
        assertEquals(listOf("0", "1", "2", "5"), picks.lines(rows).map { it.line.text })
        picks.clear()
        assertFalse(picks.open)
    }
}
