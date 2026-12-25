package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.R
import com.lechixy.lyri.components.rememberPlayPausePainter
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackCommand
import kotlinx.coroutines.delay

/** The narrowest place the five buttons fit in. */
internal val ControlsWidth = 272.dp
internal val ControlsHeight = 64.dp

private const val TIMING_STEP_MS = 100L
private const val HOLD_AFTER_MS = 450L
private const val HOLD_STEP_MS = 90L

/**
 * Plays, pauses and skips in the app the music comes from, with the tools for the lyrics at both ends. Setting the
 * lyrics' timing takes the same place, so the words stay in sight meanwhile. [timed] is false for lyrics without timing.
 */
@Composable
internal fun SongControls(nowPlaying: NowPlaying, timed: Boolean, offsetMs: Long, actions: LyricsActions, accent: Color, modifier: Modifier = Modifier) {
    var timing by remember(nowPlaying.songKey()) { mutableStateOf(false) }
    AnimatedContent(
        timing && timed, modifier.fillMaxWidth().height(ControlsHeight), label = "controls",
        transitionSpec = { fadeIn(tween(200, delayMillis = 60)) togetherWith fadeOut(tween(120)) },
    ) { setting ->
        Row(Modifier.fillMaxWidth().height(ControlsHeight), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            if (setting) LyricsTiming(offsetMs, actions, accent) { timing = false }
            else {
                val controls = nowPlaying.controls
                ControlButton(R.drawable.ic_lyrics_timing, stringResource(R.string.lyrics_timing), { timing = true }, enabled = timed, tint = accent.takeIf { offsetMs != 0L })
                ControlButton(R.drawable.ic_skip_previous, stringResource(R.string.control_previous), { actions.onCommand(PlaybackCommand.Previous) }, enabled = controls.previous, icon = 30.dp)
                PlayButton(nowPlaying.speed > 0f, controls.playPause, actions.onCommand)
                ControlButton(R.drawable.ic_skip_next, stringResource(R.string.control_next), { actions.onCommand(PlaybackCommand.Next) }, enabled = controls.next, icon = 30.dp)
                ControlButton(R.drawable.ic_lyrics_search, stringResource(R.string.lyrics_search), actions.onSearch)
            }
        }
    }
}

@Composable
private fun PlayButton(playing: Boolean, enabled: Boolean, onCommand: (PlaybackCommand) -> Unit) {
    val content = LocalContentColor.current
    val icon = if (content.luminance() > 0.5f) Color.Black else Color.White
    IconButton(
        { onCommand(if (playing) PlaybackCommand.Pause else PlaybackCommand.Play) }, Modifier.size(60.dp), enabled,
        colors = IconButtonDefaults.iconButtonColors(content.copy(alpha = 0.94f), icon, content.copy(alpha = 0.3f), icon.copy(alpha = 0.6f)),
    ) {
        Icon(rememberPlayPausePainter(playing), stringResource(if (playing) R.string.control_pause else R.string.control_play), Modifier.size(32.dp))
    }
}

@Composable
private fun ControlButton(
    drawable: Int, label: String, onClick: () -> Unit, enabled: Boolean = true, tint: Color? = null, icon: Dp = 22.dp,
    interactions: MutableInteractionSource? = null,
) {
    val content = LocalContentColor.current
    IconButton(
        onClick, Modifier.size(48.dp), enabled,
        colors = IconButtonDefaults.iconButtonColors(Color.Transparent, tint ?: content.copy(alpha = 0.86f), Color.Transparent, content.copy(alpha = 0.28f)),
        interactionSource = interactions,
    ) { Icon(painterResource(drawable), label, Modifier.size(icon)) }
}

@Composable
private fun LyricsTiming(offsetMs: Long, actions: LyricsActions, accent: Color, onDone: () -> Unit) {
    val style = lyricTextStyle(18.sp, 680).copy(fontFeatureSettings = "tnum")
    // Room as wide as the "done" button, so the value stands in the middle.
    ControlButton(R.drawable.ic_reset, stringResource(R.string.lyrics_timing_reset), actions.onOffsetReset, enabled = offsetMs != 0L)
    StepButton(R.drawable.ic_remove, stringResource(R.string.lyrics_timing_earlier)) { actions.onOffset(-TIMING_STEP_MS) }
    Column(Modifier.width(84.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.lyrics_timing_value, timingText(offsetMs)), style = style, maxLines = 1)
        val hint = when {
            offsetMs > 0 -> R.string.lyrics_timing_is_later
            offsetMs < 0 -> R.string.lyrics_timing_is_earlier
            else -> R.string.lyrics_timing
        }
        Text(stringResource(hint), style = lyricTextStyle(11.sp, 560), color = LocalContentColor.current.copy(alpha = 0.68f), maxLines = 1)
    }
    StepButton(R.drawable.ic_add, stringResource(R.string.lyrics_timing_later)) { actions.onOffset(TIMING_STEP_MS) }
    ControlButton(R.drawable.ic_check, stringResource(R.string.lyrics_timing_done), onDone, tint = accent)
}

/** "+0.3", "−1.2" or "0.0", in the user's language. */
internal fun timingText(offsetMs: Long): String = if (offsetMs == 0L) "%.1f".format(0.0) else "%+.1f".format(offsetMs / 1000.0)

/** Steps once when tapped and goes on while it is held. */
@Composable
private fun StepButton(drawable: Int, label: String, onStep: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val step by rememberUpdatedState(onStep)
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        held = false
        delay(HOLD_AFTER_MS)
        held = true
        while (true) {
            step()
            delay(HOLD_STEP_MS)
        }
    }
    // Letting go after holding is a click too, but not one more step.
    ControlButton(drawable, label, { if (held) held = false else step() }, icon = 26.dp, interactions = interactions)
}
