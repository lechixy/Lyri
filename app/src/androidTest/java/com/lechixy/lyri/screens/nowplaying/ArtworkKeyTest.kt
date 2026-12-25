package com.lechixy.lyri.screens.nowplaying

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArtworkKeyTest {
    private fun track(artwork: Bitmap?) = NowPlaying(
        PlaybackOrigin.MediaSession("test"), "Song", "Artist", "Album", 200_000, 0, 0, 1f, null, artwork,
    )

    /** Spotify publishes a track first and its cover bitmap in a later update; the backdrop must pick the cover up. */
    @Test fun keyChangesWhenBitmapArrives() {
        assertNotEquals(track(null).artworkKey(), track(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)).artworkKey())
    }

    /** Spotify first sends a grey disc for a song whose cover it has yet to load. */
    @Test fun keyChangesWhenTheCoverReplacesAPlaceholder() {
        fun cover(color: Int) = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        assertNotEquals(track(cover(0xFF777777.toInt())).artworkKey(), track(cover(0xFFB3261E.toInt())).artworkKey())
    }

    /** A new bitmap object for the same cover (every pause or seek) must not restart the crossfade. */
    @Test fun keyStableForSameCover() {
        assertEquals(
            track(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)).artworkKey(),
            track(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)).artworkKey(),
        )
    }
}
