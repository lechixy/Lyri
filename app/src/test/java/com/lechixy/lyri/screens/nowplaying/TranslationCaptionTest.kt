package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.VocalLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranslationCaptionTest {
    private fun line(text: String, start: Long, end: Long, backing: String? = null) =
        LyricRow.Line(LyricLine(text, start, end), end, backing = backing?.let { VocalLayer(LyricLine(it, start, end)) })

    private val lines = listOf(line("one", 1_000, 2_000), line("two", 2_000, 3_000), line("three", 9_000, 10_000, "echo"))
    private val meanings = mapOf("one" to "bir", "three" to "uc", "echo" to "yanki")

    @Test fun theCaptionFollowsTheLine() {
        assertNull(captionAt(lines, meanings, 500))
        assertEquals("bir", captionAt(lines, meanings, 1_500))
        assertNull("a line in the user's language has none", captionAt(lines, meanings, 2_500))
        assertEquals("uc\nyanki", captionAt(lines, meanings, 9_500))
        assertEquals("uc\nyanki", captionAt(lines, meanings, 11_000))
        assertNull(captionAt(lines, meanings, 11_300))
    }
}
