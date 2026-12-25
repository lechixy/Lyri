package com.lechixy.lyri.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressGlideTest {
    private val first = SongKey("a", "x", null)
    private val second = SongKey("b", "x", null)

    /** The bar follows a song exactly, runs back when the next one starts, then follows that one. */
    @Test fun glidesOnlyBetweenSongs() {
        val glide = ProgressGlide()
        assertEquals(0.5f, glide.at(first, 0.5f, 1_000), 0f)
        assertEquals(0.9f, glide.at(first, 0.9f, 5_000), 0f)
        assertEquals(0.9f, glide.at(second, 0f, 5_016), 1e-4f)
        assertTrue(glide.at(second, 0f, 5_250) in 0.1f..0.8f)
        assertEquals(0.01f, glide.at(second, 0.01f, 5_700), 1e-6f)
    }
}
