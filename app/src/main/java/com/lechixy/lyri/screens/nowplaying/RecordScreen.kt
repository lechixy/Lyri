package com.lechixy.lyri.screens.nowplaying

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.R
import com.lechixy.lyri.data.playback.PlaybackCommand
import com.lechixy.lyri.data.playback.positionAt
import com.lechixy.lyri.data.settings.CoverStyle
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.edgeLightLook
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed
import com.lechixy.lyri.screens.nowplaying.tunnel.TunnelLyrics
import com.lechixy.lyri.screens.nowplaying.tunnel.TunnelSky
import kotlinx.coroutines.delay

/** The part of the lyrics to record, in their own time. */
internal class Take(val startMs: Long, val endMs: Long) {
    /** The same in the song's time, with a moment before the first word and after the last one. */
    fun inSong(offsetMs: Long, durationMs: Long): LongRange {
        val end = endMs + offsetMs + AFTER_MS
        return (startMs + offsetMs - BEFORE_MS).coerceAtLeast(0)..if (durationMs > 0) end.coerceAtMost(durationMs - ENDING_MS) else end
    }
}

private const val BEFORE_MS = 1_000L
private const val AFTER_MS = 900L
/** The player would go on to the next song. */
private const val ENDING_MS = 250L
private const val COUNT_FROM = 3
private const val COUNT_MS = 900L
/** How long the picture stays clean after the end, so that it is easy to cut there. */
private const val STAYS_CLEAN_MS = 1_200L
/** A song that has stood still for so long was paused by someone, or never started. */
private const val GIVES_UP_MS = 4_000L

private enum class RecordLook { Tunnel, Lines, Record }
private enum class RecordPhase { Ready, Counting, Running }

/** What the apps that show such videos lay over them, as shares of a 9:16 picture's width or height. */
private const val COVERED_TOP = 0.08f
private const val COVERED_BOTTOM = 0.2f
private const val COVERED_END = 0.14f
private const val COVERED_START = 0.055f

/**
 * An upright picture of the song without any controls, for the device's own screen recorder. It counts down, plays the
 * [take] and stops. What matters stays inside a 9:16 picture, clear of what video apps lay over it.
 */
@Composable
internal fun RecordScreen(state: NowPlayingUiState.Playing, settings: LyriSettings, take: Take, actions: LyricsActions, onClose: () -> Unit) {
    val song by rememberUpdatedState(state)
    val lyrics = state.lyrics as? LyricsUiState.Timed ?: return
    val nowPlaying = state.nowPlaying
    val frameTime = rememberFrameClock()
    val motion = rememberMotionAllowed(particles = true)
    val cover = rememberCover(nowPlaying)
    val album = animatedAlbum(cover?.album ?: DefaultAlbumColors)
    val span = take.inSong(state.offsetMs, nowPlaying.durationMs)
    var phase by remember { mutableStateOf(RecordPhase.Ready) }
    var count by remember { mutableIntStateOf(COUNT_FROM) }
    var look by remember { mutableStateOf(if (settings.coverStyle != CoverStyle.Cover) RecordLook.Record else RecordLook.Lines) }

    fun stop() {
        actions.onCommand(PlaybackCommand.Pause)
        phase = RecordPhase.Ready
    }
    BackHandler { if (phase == RecordPhase.Ready) onClose() else stop() }
    LaunchedEffect(phase) {
        fun position() = song.nowPlaying.positionAt(frameTime())
        when (phase) {
            RecordPhase.Ready -> {
                actions.onSeek(span.first)
                // Playing, the part goes round to show what the look is like.
                while (true) {
                    delay(500)
                    if (song.nowPlaying.speed > 0f && position() !in span.first - 2_000..span.last) {
                        actions.onSeek(span.first)
                        delay(1_000)
                    }
                }
            }
            RecordPhase.Counting -> {
                actions.onCommand(PlaybackCommand.Pause)
                actions.onSeek(span.first)
                for (left in COUNT_FROM downTo 1) {
                    count = left
                    delay(COUNT_MS)
                }
                actions.onCommand(PlaybackCommand.Play)
                phase = RecordPhase.Running
            }
            RecordPhase.Running -> {
                var still = 0L
                while (position() < span.last && still < GIVES_UP_MS) {
                    delay(50)
                    still = if (song.nowPlaying.speed > 0f) 0 else still + 50
                }
                actions.onCommand(PlaybackCommand.Pause)
                delay(STAYS_CLEAN_MS)
                phase = RecordPhase.Ready
            }
        }
    }

    AlbumTheme(album, onBackdrop = true) { CompositionLocalProvider(LocalContentColor provides Color.White, LocalLyricScale provides settings.textSize.scale) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
            val width = minOf(maxWidth, maxHeight * 9 / 16)
            val upright = maxWidth <= maxHeight * 9 / 16
            val tall = if (upright) maxHeight.value / maxWidth.value else 16 / 9f
            Box(if (upright) Modifier.fillMaxSize() else Modifier.size(width, maxHeight), Alignment.Center) {
                Picture(state, lyrics, settings, look, frameTime, cover, album, motion, tall)
                AnimatedVisibility(phase == RecordPhase.Counting, enter = fadeIn(tween(160)), exit = fadeOut(tween(120))) {
                    AnimatedContent(
                        count, label = "countdown", contentAlignment = Alignment.Center,
                        transitionSpec = { (fadeIn(tween(140)) + scaleIn(spring(0.6f, 380f), if (motion) 1.7f else 1f)) togetherWith (fadeOut(tween(160)) + scaleOut(tween(200), if (motion) 0.6f else 1f)) },
                    ) { Text("$it", Modifier.testTag("countdown"), style = lyricTextStyle(132.sp, 760)) }
                }
            }
            // The words cannot be scrolled out of the picture. While it records, a touch ends that.
            val recording = phase != RecordPhase.Ready
            Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (recording) stringResource(R.string.record_stop) else null) { if (recording) stop() })
            // Beside the picture where there is room for it, else over its lower end.
            val side = (maxWidth - width) / 2
            val beside = side >= 320.dp
            AnimatedVisibility(phase == RecordPhase.Ready, Modifier.align(if (beside) Alignment.CenterEnd else Alignment.BottomCenter), fadeIn(tween(220)), fadeOut(tween(160))) {
                Panel(look, lyrics.tunnel.isNotEmpty(), span, album.primary, Modifier.widthIn(max = if (beside) minOf(side, 444.dp) else 444.dp), { look = it }, onClose) { phase = RecordPhase.Counting }
            }
        }
    } }
}

@Composable
private fun Panel(look: RecordLook, tunnel: Boolean, span: LongRange, accent: Color, modifier: Modifier, onLook: (RecordLook) -> Unit, onClose: () -> Unit, onStart: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier.safeDrawingPadding().padding(12.dp).border(1.dp, accent.copy(alpha = 0.28f), shape)
            .background(mixOklab(Night, accent, 0.2f).copy(alpha = 0.96f), shape).verticalScroll(rememberScrollState()).padding(16.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        val quiet = LocalContentColor.current.copy(alpha = 0.74f)
        val small = lyricTextStyle(13.5.sp, 520).copy(letterSpacing = 0.em, lineHeight = 1.4.em)
        Text(stringResource(R.string.record_screen), style = lyricTextStyle(19.sp, 700))
        Text(stringResource(R.string.record_hint), color = quiet, style = small)
        Choices {
            Choice(stringResource(R.string.record_look_tunnel), look == RecordLook.Tunnel, accent, tunnel, R.drawable.ic_tunnel) { onLook(RecordLook.Tunnel) }
            Choice(stringResource(R.string.record_look_lines), look == RecordLook.Lines, accent, icon = R.drawable.ic_timing_line) { onLook(RecordLook.Lines) }
            Choice(stringResource(R.string.cover_style_vinyl), look == RecordLook.Record, accent, icon = R.drawable.ic_record) { onLook(RecordLook.Record) }
        }
        Text(stringResource(R.string.record_span, formatTime(span.first), formatTime(span.last)), color = quiet, style = small)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) {
            TextButton(onClose) { Text(stringResource(R.string.action_close)) }
            Button(onStart) { Text(stringResource(R.string.record_start)) }
        }
    }
}

/** The song in its [look], filling a box that is [tall] times as high as it is wide. */
@Composable
private fun Picture(
    state: NowPlayingUiState.Playing, lyrics: LyricsUiState.Timed, settings: LyriSettings, look: RecordLook,
    frameTime: () -> Long, cover: Cover?, album: AlbumColors, motion: Boolean, tall: Float,
) = BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
    val nowPlaying = state.nowPlaying
    val paused = nowPlaying.speed == 0f
    val position = { nowPlaying.positionAt(frameTime()) - state.offsetMs }
    val words = remember(lyrics.rows) { wordStarts(lyrics.rows) }
    val mood = remember(lyrics.rows) { songMood(lyrics.rows) }
    val pulse = { wordPulse(words, position()) }
    val sky = remember { TunnelSky() }
    // The 9:16 picture in the middle, less what is laid over it.
    val height = maxWidth * minOf(tall, 16 / 9f)
    val start = maxWidth * COVERED_START
    val top = (maxHeight - height) / 2 + height * COVERED_TOP
    val end = maxWidth * COVERED_END
    val bottom = (maxHeight - height) / 2 + height * COVERED_BOTTOM
    val clear = with(LocalDensity.current) { Rect(start.toPx(), top.toPx(), (maxWidth - end).toPx(), (maxHeight - bottom).toPx()) }
    SideEffect { sky.stage = clear }
    NowPlayingBackdrop(
        BackdropState(
            cover?.image, album.takeIf { cover != null }, look == RecordLook.Tunnel, settings.tunnelBackdrop, dark = true, motion, paused,
            EdgeLightState(settings.edgeLightLook, bare = true, frameTime, pulse), mood.takeIf { settings.songMood },
        ) { if (paused) PAUSED_STARS else if (look == RecordLook.Tunnel || !settings.starSync) 1.0 else starSpeed(lyrics.rows, position()) },
        sky,
    )
    val wide = maxWidth - start - end
    Crossfade(look, Modifier.fillMaxSize().padding(start, top, end, bottom), tween(420), label = "look") { shown ->
        when (shown) {
            RecordLook.Tunnel -> TunnelLyrics(lyrics.tunnel, lyrics.themes, position, sky, album.primary, motion, settings.particles, stringResource(R.string.tunnel_description), Modifier.fillMaxSize())
            RecordLook.Lines -> LyricsList(
                lyrics.rows, position, Modifier.fillMaxSize(), lyrics.themes, album.primary, motion, settings.particles, wide, romanized = lyrics.romanized, translated = lyrics.translated,
            )
            RecordLook.Record -> Column(Modifier.fillMaxSize(), Arrangement.Center) {
                val style = settings.coverStyle.takeIf { it != CoverStyle.Cover } ?: CoverStyle.Vinyl
                val record = rememberCoverLook(style, album, !paused, motion, frameTime, pulse) { if (nowPlaying.durationMs > 0) nowPlaying.positionAt(frameTime()).toFloat() / nowPlaying.durationMs else 0f }
                Cover(cover?.image, 18.dp, record, Modifier.padding(start = wide * 0.06f).size(minOf(wide * 0.84f, height * 0.38f)).coverAura(album, !paused, motion, frameTime, pulse, record::round))
                Spacer(Modifier.height(height * 0.03f))
                Text(nowPlaying.title, style = lyricTextStyle(24.sp, 720), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(nowPlaying.artist.orEmpty(), color = LocalContentColor.current.copy(alpha = 0.7f), style = lyricTextStyle(16.sp, 560), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(height * 0.02f))
                MiniLyrics(state, settings.particles, nextLine = false, album.primary, Modifier.fillMaxWidth().height(height * 0.19f))
            }
        }
    }
    Text(stringResource(R.string.app_name), Modifier.padding(start = start, top = (top - 30.dp).coerceAtLeast(0.dp)), LocalContentColor.current.copy(alpha = 0.72f), style = lyricTextStyle(17.sp, 720))
}
