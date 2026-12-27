package com.lechixy.lyri.screens.nowplaying

import android.text.format.DateFormat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.data.playback.positionAt
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.edgeLightLook
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed
import com.lechixy.lyri.screens.nowplaying.tunnel.TunnelSky
import com.lechixy.lyri.screens.nowplaying.weather.rememberWeather
import java.util.Date
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay

/** How long a paused song stays on the stage before only the clock is left. */
private const val PAUSED_STAYS_MS = 60_000L
/** How far everything wanders, so that nothing burns into the screen. */
private val Wander = 22.dp

/** Where things have wandered to at [ms], from -1 to 1 each way: slowly, and not back on the same way. */
internal fun stageWander(ms: Long): Offset = Offset(sin(2 * PI * ms / 420_000.0).toFloat(), sin(2 * PI * ms / 660_000.0 + 1).toFloat())

/** The screen saver: the song with its lyrics, large enough to read across the room, or a dim clock while nothing plays. */
@Composable
internal fun Stage(state: NowPlayingUiState, settings: LyriSettings, onLit: (Boolean) -> Unit = {}) {
    val playing = state as? NowPlayingUiState.Playing
    val running = playing != null && playing.nowPlaying.speed > 0f
    var lit by remember { mutableStateOf(playing != null) }
    LaunchedEffect(playing != null, running) {
        if (playing != null && !running) delay(PAUSED_STAYS_MS)
        lit = running
    }
    LaunchedEffect(lit) { onLit(lit) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Crossfade(lit && playing != null, animationSpec = tween(1_200), label = "stage") { song ->
                if (song && playing != null) StageSong(playing, settings) else NightClock()
            }
        }
    }
}

@Composable
private fun StageSong(state: NowPlayingUiState.Playing, settings: LyriSettings) {
    val nowPlaying = state.nowPlaying
    val frameTime = rememberFrameClock()
    val motion = rememberMotionAllowed(particles = true)
    val cover = rememberCover(nowPlaying)
    val album = animatedAlbum(cover?.album ?: DefaultAlbumColors)
    val rows = (state.lyrics as? LyricsUiState.Timed)?.rows
    val words = remember(rows) { rows?.let(::wordStarts) ?: longArrayOf() }
    val mood = remember(rows) { rows?.let(::songMood) }
    val position = { nowPlaying.positionAt(frameTime()) - state.offsetMs }
    val pulse = { wordPulse(words, position()) }
    val paused = nowPlaying.speed == 0f
    val sky = remember { TunnelSky() }
    val weather = rememberWeather(settings)
    NowPlayingBackdrop(
        BackdropState(
            cover?.image, album.takeIf { cover != null }, tunnel = false, settings.tunnelBackdrop, dark = true, motion, paused,
            EdgeLightState(settings.edgeLightLook, bare = true, frameTime, pulse), mood.takeIf { settings.songMood }, weather,
        ) { if (paused) PAUSED_STARS else if (rows == null || !settings.starSync) 1.0 else starSpeed(rows, position()) },
        sky,
    )
    BoxWithConstraints(
        Modifier.fillMaxSize().graphicsLayer {
            val at = stageWander(frameTime())
            translationX = at.x * Wander.toPx()
            translationY = at.y * Wander.toPx()
        }.padding(Wander * 2),
    ) {
        val width = maxWidth
        val height = maxHeight
        val look = rememberCoverLook(settings.coverStyle, album, !paused, motion, frameTime, pulse, weather.cover(mood.takeIf { settings.songMood })) { if (nowPlaying.durationMs > 0) nowPlaying.positionAt(frameTime()).toFloat() / nowPlaying.durationMs else 0f }
        val aura = Modifier.coverAura(album, !paused, motion, frameTime, pulse, look::round)
        if (width > height) {
            val coverSize = minOf(width * 0.26f, height * 0.44f)
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(maxOf(coverSize, 180.dp))) {
                    StageClock((height * 0.13f).coerceIn(30.dp, 88.dp))
                    Spacer(Modifier.height(height * 0.05f))
                    Cover(cover?.image, 18.dp, look, Modifier.size(coverSize).then(aura))
                    Spacer(Modifier.height(height * 0.04f))
                    TrackInfo(nowPlaying, 24.sp, 2, Modifier.fillMaxWidth())
                }
                Spacer(Modifier.width(width * 0.06f))
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) { StageLyrics(state, settings, album, minOf(height * 0.7f, 420.dp)) }
            }
        } else Column(Modifier.fillMaxSize(), Arrangement.Center) {
            StageClock((height * 0.08f).coerceIn(40.dp, 88.dp))
            Spacer(Modifier.height(height * 0.04f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(cover?.image, 16.dp, look, Modifier.size(width * 0.32f).then(aura))
                Spacer(Modifier.width(24.dp))
                TrackInfo(nowPlaying, 24.sp, 2, Modifier.weight(1f))
            }
            Spacer(Modifier.height(height * 0.05f))
            StageLyrics(state, settings, album, minOf(height * 0.42f, 420.dp))
        }
    }
}

@Composable
private fun StageLyrics(state: NowPlayingUiState.Playing, settings: LyriSettings, album: AlbumColors, height: Dp) {
    // Without timed lyrics it would only repeat the name of the song.
    if (state.lyrics is LyricsUiState.Timed) MiniLyrics(state, settings.particles, nextLine = true, album.primary, Modifier.fillMaxWidth().height(height).testTag("stage lyrics"))
}

/** The time now; it changes with each minute. */
@Composable
private fun rememberMinute(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            value = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
private fun StageClock(height: Dp) {
    val now = rememberMinute()
    ClockText(now, with(LocalDensity.current) { height.toSp() }, 1f)
}

@Composable
private fun ClockText(now: Long, size: TextUnit, alpha: Float) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val color = LocalContentColor.current
    Column {
        Text(
            DateFormat.getTimeFormat(context).format(Date(now)), Modifier.testTag("stage clock"), color.copy(alpha = alpha),
            fontSize = size, lineHeight = size, fontWeight = FontWeight.Light, maxLines = 1,
        )
        Text(
            DateFormat.format(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), now).toString(), color = color.copy(alpha = alpha * 0.7f),
            fontSize = maxOf(size.value * 0.24f, 14f).sp, maxLines = 1,
        )
    }
}

/** Only the time, dim on black. It takes another place with each minute instead of being drawn all the time. */
@Composable
private fun NightClock() {
    val now = rememberMinute()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.graphicsLayer {
                val at = stageWander(now)
                translationX = at.x * Wander.toPx() * 3
                translationY = at.y * Wander.toPx() * 3
            },
        ) { ClockText(now, 96.sp, 0.42f) }
    }
}
