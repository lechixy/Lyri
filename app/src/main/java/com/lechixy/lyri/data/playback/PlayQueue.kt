package com.lechixy.lyri.data.playback

import com.lechixy.lyri.data.lyrics.TrackInfo

/** A song in a player's queue. Most players tell neither its album nor its length there. */
data class QueuedSong(val id: Long, val title: String?, val artist: String?, val album: String? = null, val durationMs: Long = 0)

/** What plays after the song with [activeId], or after the one called [title] when the player does not say which plays. */
internal fun List<QueuedSong>.after(activeId: Long, title: String?): TrackInfo? {
    val now = indexOfFirst { it.id == activeId }.takeIf { it >= 0 } ?: indexOfFirst { title != null && it.title == title }
    val next = getOrNull(now + 1)?.takeIf { now >= 0 } ?: return null
    // Without an artist it could be anyone's song.
    val artist = next.artist?.takeIf { it.isNotBlank() } ?: return null
    return TrackInfo(next.title?.takeIf { it.isNotBlank() } ?: return null, artist, next.album?.takeIf { it.isNotBlank() }, next.durationMs)
}

/** Whether a song from the queue, which may name fewer of its artists, is [playing]. */
internal fun TrackInfo.isLikely(playing: TrackInfo): Boolean =
    title.equals(playing.title, ignoreCase = true) && playing.artist.isNotBlank() &&
        (playing.artist.contains(artist, ignoreCase = true) || artist.contains(playing.artist, ignoreCase = true))
