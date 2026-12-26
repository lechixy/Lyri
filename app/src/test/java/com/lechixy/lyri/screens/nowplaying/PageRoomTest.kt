package com.lechixy.lyri.screens.nowplaying

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRoomTest {
    @Test fun wordsStandBesideTheSongInALyingPicture() {
        for ((width, height) in listOf(625.dp to 312.dp, 1_126.dp to 561.dp)) for (controls in listOf(true, false)) {
            val room = PageRoom(beside = true, controls, width, height)
            assertTrue(room.cover >= 120.dp && room.cover < height)
            assertTrue(room.words.left > room.song)
            assertTrue(room.words.right - room.words.left > width * 0.45f)
        }
    }

    @Test fun wordsStandBetweenTheSongAndItsProgressInAnUprightOne() {
        val room = PageRoom(beside = false, controls = true, 322.dp, 512.dp)
        assertTrue(room.words.top > room.cover)
        assertTrue(room.words.bottom < 512.dp - 100.dp)
        assertEquals(322.dp, room.words.right)
        // Without the controls the words get their place.
        assertTrue(PageRoom(beside = false, controls = false, 322.dp, 512.dp).words.bottom > room.words.bottom)
    }
}
