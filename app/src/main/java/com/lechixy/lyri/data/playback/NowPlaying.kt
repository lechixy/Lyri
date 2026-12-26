package com.lechixy.lyri.data.playback

import android.graphics.Bitmap
import com.lechixy.lyri.data.lyrics.TrackInfo

/** Where the playback information comes from. */
sealed interface PlaybackOrigin {
    data class MediaSession(val packageName: String) : PlaybackOrigin
}

/**
 * A playing track. [positionMs] was true at [anchorRealtime] (`SystemClock.elapsedRealtime`);
 * [positionAt] extrapolates from there, so callers never wait on the source for the current position.
 */
data class NowPlaying(
    val origin: PlaybackOrigin,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long,
    val positionMs: Long,
    val anchorRealtime: Long,
    val speed: Float,
    val artworkUri: String?,
    /** Sessions such as Spotify's send the cover as a bitmap with no URI. */
    val artwork: Bitmap? = null,
    val controls: PlaybackControls = PlaybackControls(),
    /** What plays after it, if the player tells. */
    val next: TrackInfo? = null,
)

fun NowPlaying.positionAt(realtime: Long): Long {
    val position = positionMs + ((realtime - anchorRealtime) * speed).toLong()
    return if (durationMs > 0) position.coerceIn(0, durationMs) else position.coerceAtLeast(0)
}

fun NowPlaying.track(): TrackInfo = TrackInfo(title, artist, album, durationMs)

fun NowPlaying.isSameTrack(other: NowPlaying?): Boolean =
    other != null && origin == other.origin && title == other.title && artist == other.artist && album == other.album
