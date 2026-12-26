package com.lechixy.lyri.data.playback

import com.lechixy.lyri.data.lyrics.TrackInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayQueueTest {
    private val queue = listOf(QueuedSong(4, "One", "A"), QueuedSong(9, "Two", "B", "Album", 60_000), QueuedSong(2, "Three", ""))

    @Test fun theSongAfterTheActiveOneIsNext() = assertEquals(TrackInfo("Two", "B", "Album", 60_000), queue.after(4, "Another"))

    @Test fun theTitleTellsWhenTheIdDoesNot() = assertEquals("Two", queue.after(-1, "One")?.title)

    @Test fun nothingIsNextWhenItIsNotKnown() {
        assertNull(queue.after(-1, "Another"))
        assertNull(queue.after(-1, null))
        assertNull("no artist", queue.after(9, "Two"))
        assertNull("the last", queue.after(2, "Three"))
        assertNull(emptyList<QueuedSong>().after(4, "One"))
    }

    @Test fun theQueueMayNameFewerArtists() {
        val queued = TrackInfo("One", "A", null, 0)
        assertTrue(queued.isLikely(TrackInfo("one", "A; B", "Album", 60_000)))
        assertFalse(queued.isLikely(TrackInfo("One", "C", null, 0)))
        assertFalse(queued.isLikely(TrackInfo("One", "", null, 0)))
    }
}
