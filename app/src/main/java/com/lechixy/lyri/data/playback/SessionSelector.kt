package com.lechixy.lyri.data.playback

import android.graphics.Bitmap
import android.media.session.PlaybackState
import com.lechixy.lyri.data.lyrics.TrackInfo

/** Plain copy of what a `MediaController` reports, so selection can be tested off-device. */
data class SessionSnapshot(
    val packageName: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val state: Int,
    val position: Long,
    val lastPositionUpdateTime: Long,
    val speed: Float,
    val artworkUri: String?,
    val artwork: Bitmap? = null,
    val actions: Long = 0L,
    val next: TrackInfo? = null,
)

sealed interface PlaybackSourceState {
    data object NoPermission : PlaybackSourceState
    data object Idle : PlaybackSourceState
    data class Active(val nowPlaying: NowPlaying) : PlaybackSourceState
}

object SessionSelector {
    /** The playing session updated last; when none plays, the session updated last. */
    fun select(sessions: List<SessionSnapshot>, allowedPackages: Set<String>?): SessionSnapshot? {
        val candidates = sessions.filter { allowedPackages == null || it.packageName in allowedPackages }
        return candidates.filter { it.state == PlaybackState.STATE_PLAYING }.maxByOrNull { it.lastPositionUpdateTime }
            ?: candidates.maxByOrNull { it.lastPositionUpdateTime }
    }

    fun toNowPlaying(session: SessionSnapshot): NowPlaying? {
        val title = session.title?.takeIf { it.isNotBlank() } ?: return null
        return NowPlaying(
            origin = PlaybackOrigin.MediaSession(session.packageName),
            title = title,
            artist = session.artist.orEmpty(),
            album = session.album?.takeIf { it.isNotBlank() },
            durationMs = session.durationMs,
            positionMs = session.position,
            anchorRealtime = session.lastPositionUpdateTime,
            speed = if (session.state == PlaybackState.STATE_PLAYING) session.speed else 0f,
            artworkUri = session.artworkUri,
            artwork = session.artwork,
            controls = playbackControls(session.actions),
            next = session.next,
        )
    }

    fun stateFor(sessions: () -> List<SessionSnapshot>, allowedPackages: Set<String>?): PlaybackSourceState {
        val all = try {
            sessions()
        } catch (_: SecurityException) {
            return PlaybackSourceState.NoPermission
        }
        val nowPlaying = select(all, allowedPackages)?.let(::toNowPlaying) ?: return PlaybackSourceState.Idle
        return PlaybackSourceState.Active(nowPlaying)
    }
}
