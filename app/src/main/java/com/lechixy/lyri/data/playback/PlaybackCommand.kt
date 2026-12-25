package com.lechixy.lyri.data.playback

import android.media.session.PlaybackState

/** What Lyri can ask the app that plays the music to do. */
sealed interface PlaybackCommand {
    data object Play : PlaybackCommand
    data object Pause : PlaybackCommand
    data object Next : PlaybackCommand
    data object Previous : PlaybackCommand
    data class SeekTo(val positionMs: Long) : PlaybackCommand
}

/** What the app that plays the music lets others do; it may change from song to song. */
data class PlaybackControls(
    val playPause: Boolean = false,
    val seek: Boolean = false,
    val next: Boolean = false,
    val previous: Boolean = false,
)

/** Reads the [actions] of a `PlaybackState`. */
fun playbackControls(actions: Long): PlaybackControls {
    fun any(flags: Long) = actions and flags != 0L
    return PlaybackControls(
        playPause = any(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE),
        seek = any(PlaybackState.ACTION_SEEK_TO),
        next = any(PlaybackState.ACTION_SKIP_TO_NEXT),
        previous = any(PlaybackState.ACTION_SKIP_TO_PREVIOUS),
    )
}
