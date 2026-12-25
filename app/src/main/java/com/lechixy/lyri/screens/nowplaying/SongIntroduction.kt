package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.settings.SongIntro
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** How long the next song shows itself, also after the last touch of its controls. */
private const val INTRO_MS = 4_500L

/**
 * How the next song shows itself for a moment, or [SongIntro.Off]. With [details] in sight it does not have to. Left to
 * itself, a wide page slides the details in; in full screen and on a narrow page, where they would push the lyrics
 * away, a small card does.
 */
internal fun songIntro(choice: SongIntro, details: Boolean, fullscreen: Boolean, wide: Boolean): SongIntro = when {
    details && !fullscreen -> SongIntro.Off
    choice == SongIntro.Automatic -> if (wide && !fullscreen) SongIntro.Details else SongIntro.Card
    else -> choice
}

/** Shows each next song as [intro] says, through [reveal] or as a card: the result says whether the card shows. */
@Composable
internal fun rememberSongCard(nowPlaying: NowPlaying, intro: SongIntro, reveal: SongReveal, details: Boolean, motion: Boolean): Boolean {
    val song = nowPlaying.title to nowPlaying.artist
    // The song that is on when the page opens needs no introduction.
    var introduced by remember { mutableStateOf(song) }
    var card by remember { mutableStateOf(false) }
    LaunchedEffect(song, intro, details) {
        val next = introduced != song
        introduced = song
        suspend fun peek(share: Float) { if (motion) reveal.peek.animateTo(share, RevealSpring) else reveal.peek.snapTo(share) }
        if (next && intro == SongIntro.Details) {
            card = false
            peek(1f)
            // Touched meanwhile, they stay as long again.
            do {
                val touches = reveal.touches
                delay(INTRO_MS)
            } while (reveal.touches != touches)
        } else if (next && intro == SongIntro.Card) {
            card = true
            if (reveal.peek.value > 0) peek(0f)
            delay(INTRO_MS)
        }
        card = false
        if (reveal.peek.value == 0f) return@LaunchedEffect
        // Details that the user keeps meanwhile are there before the passing ones go.
        if (details) {
            snapshotFlow { reveal.share.value }.first { it >= 0.99f }
            reveal.peek.snapTo(0f)
        } else peek(0f)
    }
    return card
}

/** The next song in short, over the lyrics; touches go through it. */
@Composable
internal fun SongCard(shown: Boolean, nowPlaying: NowPlaying, cover: ImageBitmap?, accent: Color, motion: Boolean, modifier: Modifier = Modifier) {
    val move = tween<androidx.compose.ui.unit.IntOffset>(520, easing = FastOutSlowInEasing)
    val shape = RoundedCornerShape(22.dp)
    AnimatedVisibility(
        shown, modifier,
        enter = if (motion) fadeIn(tween(320)) + slideInVertically(move) { -it } + scaleIn(tween(520, easing = FastOutSlowInEasing), 0.9f) else fadeIn(tween(200)),
        exit = if (motion) fadeOut(tween(360)) + slideOutVertically(move) { -it } + scaleOut(tween(520), 0.94f) else fadeOut(tween(200)),
        label = "song card",
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) {
            Row(
                Modifier.padding(12.dp).widthIn(max = 420.dp).clip(shape).background(Night.copy(alpha = 0.82f)).background(accent.copy(alpha = 0.16f))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), shape).padding(start = 10.dp, end = 22.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(cover, Color.Transparent, 12.dp, Modifier.size(56.dp))
                TrackInfo(nowPlaying, 19.sp, 1, Modifier.weight(1f, fill = false).padding(start = 14.dp))
            }
        }
    }
}
