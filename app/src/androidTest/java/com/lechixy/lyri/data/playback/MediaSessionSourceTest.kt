package com.lechixy.lyri.data.playback

import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.data.settings.SettingsRepository
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Drives a real media session. Skipped where the app has no notification access, which only the user may give. */
@RunWith(AndroidJUnit4::class)
class MediaSessionSourceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val file = File(context.cacheDir, "session-test-${SystemClock.elapsedRealtime()}.preferences_pb")
    private val source = MediaSessionSource(context, SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { file }), scope)
    private val session = MediaSession(context, "test")

    @After fun stop() {
        session.release()
        scope.cancel()
        file.delete()
    }

    @Test fun commandsReachThePlayer() = runBlocking {
        assumeTrue(source.hasPermission())
        val got = LinkedBlockingQueue<String>()
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() { got += "play" }
            override fun onPause() { got += "pause" }
            override fun onSkipToNext() { got += "next" }
            override fun onSkipToPrevious() { got += "previous" }
            override fun onSeekTo(pos: Long) { got += "seek $pos" }
        }, Handler(Looper.getMainLooper()))
        session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Test song").putLong(MediaMetadata.METADATA_KEY_DURATION, 60_000).build())
        session.setPlaybackState(
            PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 1_000, 1f)
                .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_SKIP_TO_NEXT).build(),
        )
        session.isActive = true
        val song = withTimeout(10_000) { source.state.filterIsInstance<PlaybackSourceState.Active>().first { it.nowPlaying.title == "Test song" } }.nowPlaying
        assertEquals(PlaybackControls(playPause = true, seek = true, next = true, previous = false), song.controls)
        for ((command, expected) in listOf(
            PlaybackCommand.Pause to "pause", PlaybackCommand.Play to "play", PlaybackCommand.Next to "next",
            PlaybackCommand.Previous to "previous", PlaybackCommand.SeekTo(42_000) to "seek 42000",
        )) {
            source.send(song.origin, command)
            assertEquals(expected, got.poll(5, TimeUnit.SECONDS))
        }
    }
}
