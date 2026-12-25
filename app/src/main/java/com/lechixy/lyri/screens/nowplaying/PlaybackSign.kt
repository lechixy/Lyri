package com.lechixy.lyri.screens.nowplaying

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.lechixy.lyri.components.rememberPlayPausePainter
import com.lechixy.lyri.data.playback.NowPlaying
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Players report a pause for a moment while they seek or load; only what lasts longer is a pause. */
private const val SETTLES_MS = 120L
private const val HOLD_MS = 520L

/** Tells the pauses and starts of one song from those between two songs. */
internal class PlaybackChanges {
    private var song: Any? = null
    private var playing = false
    private var sinceMs = 0L

    /** Whether the music was just paused or started again, by the user as far as one can tell. */
    fun changed(song: Any, playing: Boolean, nowMs: Long): Boolean {
        val next = song != this.song
        if (next) sinceMs = nowMs
        val changed = !next && playing != this.playing
        this.song = song
        this.playing = playing
        // A song that starts playing just after it came is one that had to load.
        return changed && !(playing && nowMs - sinceMs < LOADS_MS)
    }

    private companion object { const val LOADS_MS = 1_500L }
}

/** A large sign over the lyrics that comes and goes when the music pauses and when it goes on. Touches go through it. */
@Composable
internal fun PlaybackSign(nowPlaying: NowPlaying, motion: Boolean, modifier: Modifier = Modifier) {
    val song = nowPlaying.title to nowPlaying.artist
    val playing = nowPlaying.speed > 0f
    val changes = remember { PlaybackChanges() }
    var shown by remember { mutableStateOf<Boolean?>(null) }
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    LaunchedEffect(song, playing) {
        delay(SETTLES_MS)
        if (changes.changed(song, playing, SystemClock.uptimeMillis())) {
            // A sign that is still there turns into the other one.
            if (shown == null) scale.snapTo(if (motion) 0.55f else 1f)
            shown = playing
            coroutineScope {
                launch { alpha.animateTo(1f, tween(160, easing = LinearOutSlowInEasing)) }
                if (motion) launch { scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)) }
                delay(HOLD_MS)
            }
        }
        // Also after a change that came while the last sign was still there.
        coroutineScope {
            launch { alpha.animateTo(0f, tween(320, easing = FastOutLinearInEasing)) }
            if (motion) launch { scale.animateTo(1.3f, tween(320, easing = FastOutLinearInEasing)) }
        }
        shown = null
    }
    val sign = shown ?: return
    Box(
        modifier.testTag("playback sign").graphicsLayer {
            this.alpha = alpha.value
            scaleX = scale.value
            scaleY = scale.value
        }.size(116.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(rememberPlayPausePainter(!sign), null, Modifier.size(64.dp), Color.White) }
}
