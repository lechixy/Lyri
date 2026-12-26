package com.lechixy.lyri.screens.nowplaying

import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import com.lechixy.lyri.R
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed

/*
 * The song beside or above its lyrics: cover, title and progress. It uses the lyrics' own type and the album's accent,
 * so the page reads as one surface.
 */

/** What makes a song a different one for the page's changes; its position and cover come and go. */
internal data class SongKey(val title: String, val artist: String, val album: String?)
internal fun NowPlaying.songKey() = SongKey(title, artist, album)

/** The lyrics' type at another size. */
internal fun lyricTextStyle(size: TextUnit, weight: Int = 720) =
    TextStyle(fontSize = size, fontWeight = FontWeight(weight), letterSpacing = (-0.025).em, lineHeight = 1.18.em)

/** The picture of the [Cover]; [coverAura] lights it from behind. */
@Composable
internal fun Artwork(cover: ImageBitmap?, radius: Dp, modifier: Modifier) {
    val shape = RoundedCornerShape(radius)
    Crossfade(cover, modifier, tween(SONG_FADE_MS), label = "cover") { shown ->
        if (shown != null) Image(shown, null, Modifier.fillMaxSize().clip(shape), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize().clip(shape).background(LocalContentColor.current.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_music_note), null, Modifier.fillMaxSize(0.3f), LocalContentColor.current.copy(alpha = 0.35f))
        }
    }
}

@Composable
internal fun TrackInfo(nowPlaying: NowPlaying, titleSize: TextUnit, titleLines: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    AnimatedContent(
        nowPlaying, modifier, contentKey = { it.songKey() }, contentAlignment = Alignment.CenterStart, label = "song",
        transitionSpec = {
            (fadeIn(tween(420, delayMillis = 140)) + slideInVertically(tween(480, delayMillis = 100, easing = FastOutSlowInEasing)) { it / 4 }) togetherWith
                (fadeOut(tween(240)) + slideOutVertically(tween(300, easing = FastOutSlowInEasing)) { -it / 6 })
        },
    ) { song ->
        val appName = remember(song.origin) {
            when (val origin = song.origin) {
                is PlaybackOrigin.MediaSession -> runCatching {
                    context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(origin.packageName, 0)).toString()
                }.getOrDefault(origin.packageName)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(song.title, style = lyricTextStyle(titleSize), maxLines = titleLines, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val style = lyricTextStyle(titleSize * 0.58f, 560)
                val color = LocalContentColor.current.copy(alpha = 0.68f)
                if (song.artist.isNotBlank()) {
                    // The artist gives way, so the app's name stays whole.
                    Text(song.artist, Modifier.weight(1f, fill = false), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, color = color)
                    Text(" · ", style = style, color = color)
                }
                val iconSize = with(LocalDensity.current) { (titleSize * 0.68f).toDp() }
                Icon(rememberAppSymbol(song.origin), null, Modifier.padding(end = 5.dp).size(iconSize), color)
                Text(appName, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, color = color)
            }
        }
    }
}

/** The sign of the app the music comes from, to be painted in the text's colour; a note for an app without one. */
@Composable
private fun rememberAppSymbol(origin: PlaybackOrigin): Painter {
    val packages = LocalContext.current.packageManager
    val symbol = remember(origin) {
        when (origin) {
            is PlaybackOrigin.MediaSession -> packages.appSymbol(origin.packageName)?.let { BitmapPainter(it.asImageBitmap(), filterQuality = FilterQuality.High) }
        }
    }
    return symbol ?: painterResource(R.drawable.ic_music_note)
}

/** The song as it stands beside its lyrics, here and in recordings: its cover, details and progress, with the [controls] under them if there are any. */
@Composable
internal fun SongStack(modifier: Modifier, nowPlaying: NowPlaying, cover: @Composable () -> Unit, progress: @Composable () -> Unit, controls: (@Composable () -> Unit)?) =
    Column(modifier, Arrangement.Center) {
        cover()
        Spacer(Modifier.height(28.dp))
        TrackInfo(nowPlaying, 27.sp, 2, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        progress()
        if (controls != null) {
            Spacer(Modifier.height(8.dp))
            controls()
        }
    }

/** What the title, the progress and the controls under the cover take at most. */
internal val SongTextHeight = 248.dp

/** The song as it stands above its lyrics. */
@Composable
internal fun SongRow(modifier: Modifier, nowPlaying: NowPlaying, cover: @Composable (Modifier) -> Unit) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    cover(Modifier.size(68.dp))
    Spacer(Modifier.width(16.dp))
    TrackInfo(nowPlaying, 20.sp, 1, Modifier.weight(1f))
}

/** Slides from where the last song was to where this one is instead of jumping. */
internal class ProgressGlide {
    private var key: SongKey? = null
    private var from = 0f
    private var sinceMs = 0L
    private var shown = 0f

    fun at(song: SongKey, progress: Float, nowMs: Long): Float {
        if (song != key) {
            // The first song has nothing to glide from.
            from = if (key == null) progress else shown
            sinceMs = nowMs
            key = song
        }
        val t = FastOutSlowInEasing.transform(((nowMs - sinceMs) / GLIDE_MS).coerceIn(0f, 1f))
        shown = from + (progress - from) * t
        return shown
    }

    private companion object { const val GLIDE_MS = 600f }
}

/** How long the bar stays where it was let go until the song is there too. */
private const val SCRUB_HOLD_MS = 400L

/**
 * The song's progress in the album's colour; [timeProvider] is a running clock read on every frame. With [onSeek] a tap or
 * a drag on the bar moves the song when the finger is lifted. With [timeLeft] the time left stands in place of the length;
 * a tap on either time asks [onTimeLeft] for the other. Their digits roll while [rolling].
 */
@Composable
internal fun Progress(
    nowPlaying: NowPlaying, positionProvider: () -> Long, timeProvider: () -> Long, accent: Color, modifier: Modifier = Modifier,
    onSeek: ((Long) -> Unit)? = null, timeLeft: Boolean = false, rolling: Boolean = true, onTimeLeft: ((Boolean) -> Unit)? = null,
) {
    if (nowPlaying.durationMs <= 0) return
    val glide = remember { ProgressGlide() }
    val track = LocalContentColor.current.copy(alpha = 0.18f)
    val song = nowPlaying.songKey()
    val duration = nowPlaying.durationMs
    var scrub by remember(song) { mutableStateOf<Float?>(null) }
    var dragging by remember(song) { mutableStateOf(false) }
    val seek by rememberUpdatedState(onSeek)
    fun progress() = (positionProvider().toFloat() / duration).coerceIn(0f, 1f)
    // Also on the place itself: a tap starts and ends between two frames, so "dragging" never seems to change.
    LaunchedEffect(dragging, scrub, song) {
        if (dragging || scrub == null) return@LaunchedEffect
        delay(SCRUB_HOLD_MS)
        scrub = null
    }
    val grown by animateFloatAsState(if (dragging) 1f else 0f, tween(140), label = "grab")
    val label = stringResource(R.string.control_seek)
    val touch = if (onSeek == null) Modifier else Modifier.pointerInput(song, duration) {
        awaitEachGesture {
            val down = awaitFirstDown()
            // The page's own sideways drag must not start here.
            down.consume()
            fun follow(x: Float) { scrub = (x / size.width).coerceIn(0f, 1f) }
            follow(down.position.x)
            dragging = true
            val lifted = drag(down.id) { follow(it.position.x); it.consume() }
            if (lifted) seek?.invoke(((scrub ?: 0f) * duration).toLong()) else scrub = null
            dragging = false
        }
    }
    Column(modifier.fillMaxWidth()) {
        Canvas(
            Modifier.fillMaxWidth().height(28.dp).semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(scrub ?: progress(), 0f..1f)
                if (onSeek != null) setProgress { onSeek((it.coerceIn(0f, 1f) * duration).toLong()); true }
            }.then(touch),
        ) {
            val high = (5 + 3 * grown).dp.toPx()
            val top = (size.height - high) / 2
            val round = CornerRadius(high / 2)
            drawRoundRect(track, Offset(0f, top), Size(size.width, high), round)
            val shown = glide.at(song, progress(), timeProvider())
            val width = (scrub ?: shown) * size.width
            drawRoundRect(accent, Offset(0f, top), Size(width.coerceAtLeast(high), high), round)
            if (grown > 0) drawCircle(accent, 8.dp.toPx() * grown, Offset(width, size.height / 2))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val style = lyricTextStyle(13.sp, 600).copy(fontFeatureSettings = "tnum", letterSpacing = 0.em)
            val color = LocalContentColor.current.copy(alpha = 0.68f)
            val position by rememberUpdatedState(positionProvider)
            // Whole seconds, so that both times change together and only then.
            val seconds by remember(song, duration) { derivedStateOf { (scrub?.let { (it * duration).toLong() } ?: position()) / 1000 } }
            // Under the finger they follow at once.
            val rolls = rolling && scrub == null && rememberMotionAllowed(particles = true)
            val interactions = remember { MutableInteractionSource() }
            val switch = if (onTimeLeft == null) Modifier else Modifier.yieldsTo(interactions, rolls)
                .clickable(interactions, null, onClickLabel = stringResource(R.string.control_switch_time)) { onTimeLeft(!timeLeft) }
            RollingTime(seconds, formatTime(seconds * 1000), style, color, rolls, switch)
            val left = (duration / 1000 - seconds).coerceAtLeast(0)
            RollingTime(if (timeLeft) left else duration / 1000, if (timeLeft) "\u2212" + formatTime(left * 1000) else formatTime(duration), style, color, rolls, switch)
        }
    }
}

internal fun formatTime(ms: Long): String {
    val seconds = ms / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
