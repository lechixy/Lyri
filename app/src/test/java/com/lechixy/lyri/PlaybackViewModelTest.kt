package com.lechixy.lyri

import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.playback.PlaybackCommand
import com.lechixy.lyri.data.playback.PlaybackSource
import com.lechixy.lyri.data.playback.PlaybackSourceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    /** The screen may turn off again as soon as the song is paused or gone. */
    @Test fun playingFollowsTheSong() = runTest(dispatcher) {
        val source = object : PlaybackSource {
            override val state = MutableStateFlow<PlaybackSourceState>(PlaybackSourceState.Idle)
            override fun refreshPermission() = Unit
            override fun send(origin: PlaybackOrigin, command: PlaybackCommand) = Unit
        }
        fun song(speed: Float) = PlaybackSourceState.Active(
            NowPlaying(PlaybackOrigin.MediaSession("pkg"), "T", "A", null, 60_000, 0, 0, speed, null),
        )
        val seen = ArrayList<Boolean>()
        val viewModel = PlaybackViewModel(source)
        backgroundScope.launch { viewModel.playing.collect { seen += it } }
        runCurrent()
        for (state in listOf(song(1f), song(0f), song(1.5f), PlaybackSourceState.NoPermission)) {
            source.state.value = state
            runCurrent()
        }
        assertEquals(listOf(false, true, false, true, false), seen)
    }
}
