package com.lechixy.lyri.data.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class NowPlayingTest {
    private fun np(
        artist: String = "A",
        durationMs: Long = 600_000,
        positionMs: Long = 0,
        anchor: Long = 0,
        speed: Float = 1f,
    ) = NowPlaying(PlaybackOrigin.MediaSession("pkg"), "T", artist, null, durationMs, positionMs, anchor, speed, null)

    @Test fun positionAdvancesWithSpeed() =
        assertEquals(12_000L, np(positionMs = 10_000, anchor = 0, speed = 1f).positionAt(2_000))

    @Test fun pausedPositionDoesNotAdvance() =
        assertEquals(10_000L, np(positionMs = 10_000, anchor = 0, speed = 0f).positionAt(60_000))

    @Test fun seekReanchorsPosition() =
        assertEquals(31_000L, np(positionMs = 30_000, anchor = 5_000, speed = 1f).positionAt(6_000))

    @Test fun positionClampedToDuration() =
        assertEquals(180_000L, np(durationMs = 180_000, positionMs = 179_000, anchor = 0, speed = 1f).positionAt(10_000))

    @Test fun unknownDurationIsNotAnUpperBound() =
        assertEquals(1_010_000L, np(durationMs = 0, positionMs = 1_000_000, anchor = 0, speed = 1f).positionAt(10_000))

    @Test fun artistFormatIsPreserved() = assertEquals("A; B", np(artist = "A; B").track().artist)
}
