package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.lyrics.LyricWord
import org.junit.Assert.assertEquals
import com.lechixy.lyri.data.lyrics.wordAccents
import org.junit.Test

class LyricStyleTest {
    @Test fun alphaFollowsDistance() {
        assertEquals(1f, rowAlpha(distance = 0, active = true, following = true), 0f)
        assertEquals(0.55f, rowAlpha(1, active = false, following = true), 0f)
        assertEquals(0.44f, rowAlpha(2, active = false, following = true), 0f)
        assertEquals(0.34f, rowAlpha(3, active = false, following = true), 0f)
        assertEquals(0.34f, rowAlpha(9, active = false, following = true), 0f)
    }

    @Test fun notFollowingIsReadable() {
        assertEquals(0.85f, rowAlpha(3, active = false, following = false), 0f)
        assertEquals(1f, rowAlpha(0, active = true, following = false), 0f)
        assertEquals(0f, rowBlurDp(3, active = false, following = false), 0f)
    }

    @Test fun blurFollowsDistance() {
        assertEquals(0f, rowBlurDp(0, active = true, following = true), 0f)
        assertEquals(0.55f, rowBlurDp(1, active = false, following = true), 0f)
        assertEquals(1.15f, rowBlurDp(2, active = false, following = true), 0f)
        assertEquals(1.9f, rowBlurDp(3, active = false, following = true), 0f)
        assertEquals(1.9f, rowBlurDp(7, active = false, following = true), 0f)
    }

    @Test fun longWordsAreAccented() {
        // Median voiced length 300 ms -> threshold max(650, 435) = 650 ms; the last word held 700 ms >= max(550, 405).
        val words = listOf(LyricWord("I ", 0, 300), LyricWord("been ", 300, 600), LyricWord("tryna ", 600, 1_400), LyricWord("call", 1_400, 2_100))
        val accents = wordAccents(words)
        assertEquals(650.0, accents.thresholdMs, 0.0)
        assertEquals(words[3], accents.ending)
        assertEquals(listOf(false, false, true, true), words.map { accents.isAccented(it) })
    }

    @Test fun punctuationOnlyWordsAreNotVoiced() {
        val words = listOf(LyricWord("ah ", 0, 2_000), LyricWord("... ", 2_000, 9_000))
        assertEquals(words[0], wordAccents(words).ending)
    }

    @Test fun dotsLightInOrder() {
        // light = clamp((p * 3 - step) * 1.25, 0, 1)
        assertEquals(0f, dotLight(progress = 0f, step = 0), 0f)
        assertEquals(0.625f, dotLight(progress = 1f / 6, step = 0), 0.0001f)
        assertEquals(1f, dotLight(progress = 0.5f, step = 0), 0f)
        assertEquals(0.625f, dotLight(progress = 0.5f, step = 1), 0.0001f)
        assertEquals(0f, dotLight(progress = 0.5f, step = 2), 0f)
        assertEquals(1f, dotLight(progress = 1f, step = 2), 0f)
    }
}
