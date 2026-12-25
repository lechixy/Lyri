package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.settings.SongIntro
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongIntroductionTest {
    private fun intro(choice: SongIntro = SongIntro.Automatic, details: Boolean = false, fullscreen: Boolean = false, wide: Boolean = true) =
        songIntro(choice, details, fullscreen, wide)

    @Test fun theWindowDecides() {
        assertEquals(SongIntro.Details, intro())
        assertEquals(SongIntro.Card, intro(wide = false))
        assertEquals(SongIntro.Card, intro(fullscreen = true))
        assertEquals("full screen hides the details", SongIntro.Card, intro(details = true, fullscreen = true))
    }

    @Test fun detailsInSightNeedNoIntroduction() {
        for (choice in SongIntro.entries) assertEquals(SongIntro.Off, intro(choice, details = true))
    }

    @Test fun theUsersChoiceCounts() {
        assertEquals(SongIntro.Details, intro(SongIntro.Details, fullscreen = true))
        assertEquals(SongIntro.Card, intro(SongIntro.Card))
        assertEquals(SongIntro.Off, intro(SongIntro.Off, wide = false))
    }

    @Test fun pausesAndStartsOfOneSongShow() {
        val changes = PlaybackChanges()
        assertFalse("the page opens", changes.changed("a", true, 0))
        assertTrue(changes.changed("a", false, 5_000))
        assertFalse(changes.changed("a", false, 6_000))
        assertTrue(changes.changed("a", true, 7_000))
    }

    /** The next song comes paused and starts once it has loaded; nobody pressed anything. */
    @Test fun theNextSongIsNoPause() {
        val changes = PlaybackChanges()
        changes.changed("a", true, 0)
        assertFalse(changes.changed("b", false, 9_000))
        assertFalse(changes.changed("b", true, 9_600))
        assertTrue(changes.changed("b", false, 9_900))
        assertTrue(changes.changed("b", true, 12_000))
    }
}
