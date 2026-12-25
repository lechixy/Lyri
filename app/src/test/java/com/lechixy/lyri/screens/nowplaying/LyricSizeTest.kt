package com.lechixy.lyri.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricSizeTest {
    @Test
    fun `lyrics keep their size on phones and grow with wide windows up to a limit`() {
        assertEquals(28f, lyricSizeSp(28f, 411f), 0f)
        assertEquals(28f, lyricSizeSp(28f, 840f), 0f)
        assertEquals(32f, lyricSizeSp(28f, 1280f), 0.01f)
        assertEquals(42.25f, lyricSizeSp(28f, 1690f), 0.01f)
        assertEquals(44f, lyricSizeSp(28f, 2500f), 0f)
    }
}
