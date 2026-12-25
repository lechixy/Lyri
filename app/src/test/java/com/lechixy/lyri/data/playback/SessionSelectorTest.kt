package com.lechixy.lyri.data.playback

import android.media.session.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionSelectorTest {
    private fun session(
        pkg: String,
        state: Int = PlaybackState.STATE_PLAYING,
        updated: Long = 0,
        title: String? = "T",
        speed: Float = 1f,
    ) = SessionSnapshot(pkg, title, "A", null, 200_000, state, 1_000, updated, speed, null)

    @Test fun prefersPlayingSession() {
        val chosen = SessionSelector.select(
            listOf(session("a", PlaybackState.STATE_PAUSED, updated = 9), session("b", updated = 1)),
            null,
        )
        assertEquals("b", chosen?.packageName)
    }

    @Test fun picksMostRecentAmongPlaying() =
        assertEquals("b", SessionSelector.select(listOf(session("a", updated = 1), session("b", updated = 5)), null)?.packageName)

    @Test fun fallsBackToMostRecentlyUpdatedWhenNonePlaying() {
        val chosen = SessionSelector.select(
            listOf(session("a", PlaybackState.STATE_PAUSED, updated = 3), session("b", PlaybackState.STATE_STOPPED, updated = 7)),
            null,
        )
        assertEquals("b", chosen?.packageName)
    }

    @Test fun respectsAllowedPackages() =
        assertEquals("b", SessionSelector.select(listOf(session("a", updated = 9), session("b", PlaybackState.STATE_PAUSED)), setOf("b"))?.packageName)

    @Test fun blankTitleIsIgnored() = assertNull(SessionSelector.toNowPlaying(session("a", title = " ")))

    @Test fun pausedSessionHasZeroSpeed() =
        assertEquals(0f, SessionSelector.toNowPlaying(session("a", PlaybackState.STATE_PAUSED))!!.speed)

    @Test fun playingSessionAnchorsAtLastUpdate() {
        val playing = SessionSelector.toNowPlaying(session("a", updated = 42))!!
        assertEquals(42L, playing.anchorRealtime)
        assertEquals(1_000L, playing.positionMs)
        assertEquals(PlaybackOrigin.MediaSession("a"), playing.origin)
    }

    @Test fun removedSessionClearsNowPlaying() = assertNull(SessionSelector.select(emptyList(), null))

    @Test fun securityExceptionMapsToNoPermission() =
        assertEquals(PlaybackSourceState.NoPermission, SessionSelector.stateFor({ throw SecurityException() }, null))

    @Test fun noSessionsMapsToIdle() =
        assertEquals(PlaybackSourceState.Idle, SessionSelector.stateFor({ emptyList() }, null))

    @Test fun controlsFollowWhatTheAppAllows() {
        val actions = PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SEEK_TO
        assertEquals(PlaybackControls(playPause = true, seek = true, next = true, previous = false), playbackControls(actions))
        assertEquals(PlaybackControls(), playbackControls(0))
    }
}
