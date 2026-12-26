package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lechixy.lyri.R
import com.lechixy.lyri.components.rememberPlayPausePainter
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackCommand
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed
import kotlinx.coroutines.delay

/** The narrowest place the five buttons fit in. */
internal val ControlsWidth = 272.dp
internal val ControlsHeight = 64.dp
/** How long a player may take to go on after a change of the song. */
private const val SONG_CHANGE_MS = 1_200L

/**
 * Plays, pauses and skips in the app the music comes from, with the tools for the lyrics at both ends. The first of them
 * opens the lyrics' [timing] in a bubble. [timed] is false for lyrics without timing. Without [tools] their places stay empty.
 */
@Composable
internal fun SongControls(
    nowPlaying: NowPlaying, timed: Boolean, offsetMs: Long, actions: LyricsActions, accent: Color, modifier: Modifier = Modifier,
    timing: MutableState<Boolean> = remember(nowPlaying.songKey()) { mutableStateOf(false) }, tools: Boolean = true,
) {
    val motion = rememberMotionAllowed(particles = true)
    val open = timing.value && timed
    Row(modifier.fillMaxWidth().height(ControlsHeight), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        val controls = nowPlaying.controls
        val change = remember { SongChange() }
        fun skip(command: PlaybackCommand) { change.begins(); actions.onCommand(command) }
        // A skip pushes the play button along a little.
        val nudge = rememberStepMotion(motion, damping = 0.4f, stiffness = 420f)
        if (!tools) Spacer(Modifier.size(48.dp)) else Box {
            TimingButton(open, timed, accent.takeIf { offsetMs != 0L }, accent, motion) { timing.value = it }
            TimingBubble(open, offsetMs, actions, accent, motion) { timing.value = false }
        }
        SkipButton(stringResource(R.string.control_previous), false, controls.previous, accent, motion) { nudge.push(-190f); skip(PlaybackCommand.Previous) }
        PlayButton(change.steady(nowPlaying.speed > 0f), controls.playPause, accent, motion, Modifier.graphicsLayer { translationX = nudge.value.dp.toPx() }) { change.ends(); actions.onCommand(it) }
        SkipButton(stringResource(R.string.control_next), true, controls.next, accent, motion) { nudge.push(190f); skip(PlaybackCommand.Next) }
        if (!tools) {
            Spacer(Modifier.size(48.dp))
            return@Row
        }
        val glance = rememberStepMotion(motion, damping = 0.35f, stiffness = 300f)
        ControlButton(
            R.drawable.ic_lyrics_search, stringResource(R.string.lyrics_search), { glance.push(260f); actions.onSearch() }, motion,
            modifier = Modifier.graphicsLayer { rotationZ = glance.value },
        )
    }
}

/** Opens and closes the timing. Open, the clock is filled and stands on a disc of the [accent]; [moved] colours it while the lyrics are moved. */
@Composable
private fun TimingButton(open: Boolean, enabled: Boolean, moved: Color?, accent: Color, motion: Boolean, onOpen: (Boolean) -> Unit) {
    val content = LocalContentColor.current
    val interactions = remember { MutableInteractionSource() }
    val share = animateFloatAsState(if (open) 1f else 0f, if (motion) spring(0.6f, 380f) else snap(), label = "timing is open")
    // The hands run on as it opens and back as it closes.
    val hands = animateFloatAsState(if (open) 360f else 0f, if (motion) spring(0.75f, 160f) else snap(), label = "hands")
    IconToggleButton(
        open, onOpen, Modifier.size(48.dp).yieldsTo(interactions, motion), enabled,
        colors = IconButtonDefaults.iconToggleButtonColors(
            Color.Transparent, moved ?: content.copy(alpha = 0.86f), Color.Transparent, content.copy(alpha = 0.28f), Color.Transparent, accent,
        ),
        interactionSource = interactions,
    ) {
        Box(
            Modifier.fillMaxSize().drawBehind { drawCircle(accent, size.minDimension * 0.44f * share.value.coerceAtLeast(0f), alpha = 0.24f * share.value.coerceIn(0f, 1f)) },
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(open, Modifier.graphicsLayer { rotationZ = hands.value }, tween(180), label = "clock") {
                Icon(painterResource(if (it) R.drawable.ic_lyrics_timing_on else R.drawable.ic_lyrics_timing), stringResource(R.string.lyrics_timing).takeIf { _ -> it == open }, Modifier.size(24.dp))
            }
        }
    }
}

/** Its arrow is drawn back under the finger and flies into the string beside it, which sounds in the [accent]. */
@Composable
private fun SkipButton(label: String, forward: Boolean, enabled: Boolean, accent: Color, motion: Boolean, onClick: () -> Unit) {
    val skips = rememberSkipMotion(motion)
    val content = LocalContentColor.current
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    IconButton(
        { skips.skip(); onClick() }, Modifier.size(48.dp), enabled,
        colors = IconButtonDefaults.iconButtonColors(Color.Transparent, content.copy(alpha = 0.86f), Color.Transparent, content.copy(alpha = 0.28f)),
        interactionSource = interactions,
    ) { SkipSign(label, forward, pressed, skips, accent, motion, 30.dp) }
}

/** Players say for a moment that they stopped while they change the song; the play button must not flash then. */
@Stable
private class SongChange {
    private var count by mutableIntStateOf(0)
    private var settling by mutableStateOf(false)
    private var before = false

    fun begins() {
        count++
        settling = true
    }

    /** The user pauses or plays: that shows at once. */
    fun ends() { settling = false }

    /** Whether the music plays, but a stop right after a change of the song counts only once it lasts. */
    @Composable
    fun steady(playing: Boolean): Boolean {
        LaunchedEffect(count) {
            if (!settling) return@LaunchedEffect
            delay(SONG_CHANGE_MS)
            settling = false
        }
        val shown = playing || (settling && before)
        SideEffect { before = shown }
        return shown
    }
}

/** Round while the music plays, squarer while it is paused. */
@Composable
private fun PlayButton(playing: Boolean, enabled: Boolean, accent: Color, motion: Boolean, modifier: Modifier, onCommand: (PlaybackCommand) -> Unit) {
    val icon = onColor(accent)
    val interactions = remember { MutableInteractionSource() }
    val corner by animateIntAsState(if (playing) 50 else 34, if (motion) spring(0.5f, 420f) else snap(), label = "corner")
    IconButton(
        { onCommand(if (playing) PlaybackCommand.Pause else PlaybackCommand.Play) }, modifier.size(60.dp).yieldsTo(interactions, motion), enabled,
        colors = IconButtonDefaults.iconButtonColors(accent, icon, accent.copy(alpha = 0.3f), icon.copy(alpha = 0.6f)),
        interactionSource = interactions, shape = RoundedCornerShape(corner.coerceIn(0, 50)),
    ) {
        Icon(rememberPlayPausePainter(playing), stringResource(if (playing) R.string.control_pause else R.string.control_play), Modifier.size(32.dp))
    }
}

/** The [modifier] is the icon's. */
@Composable
internal fun ControlButton(
    drawable: Int, label: String, onClick: () -> Unit, motion: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, icon: Dp = 22.dp,
    interactions: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val content = LocalContentColor.current
    IconButton(
        onClick, Modifier.size(48.dp).yieldsTo(interactions, motion), enabled,
        colors = IconButtonDefaults.iconButtonColors(Color.Transparent, content.copy(alpha = 0.86f), Color.Transparent, content.copy(alpha = 0.28f)),
        interactionSource = interactions,
    ) {
        Icon(painterResource(drawable), label, modifier.size(icon))
    }
}
