package com.lechixy.lyri.screens.nowplaying

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.core.graphics.get
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.settings.TunnelBackdrop
import com.lechixy.lyri.screens.nowplaying.tunnel.TunnelBackground
import com.lechixy.lyri.screens.nowplaying.tunnel.TunnelSky

/** Identity of the cover shown for a track; the bitmap object changes on every playback update, this does not. */
internal data class ArtworkKey(val title: String, val artist: String?, val album: String?, val uri: String?, val picture: Int?)

// picture: players such as Spotify send the cover in a later update than the track itself, and a grey disc until then.
internal fun NowPlaying.artworkKey() = ArtworkKey(title, artist, album, artworkUri, artwork?.fingerprint())

/** Tells one picture from another by its size and a grid of its pixels. */
private fun Bitmap.fingerprint(): Int {
    // The pixels of a hardware bitmap can only be read from a copy.
    val readable = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
    var hash = 31 * width + height
    for (y in 0 until GRID) for (x in 0 until GRID) hash = 31 * hash + readable[(2 * x + 1) * width / (2 * GRID), (2 * y + 1) * height / (2 * GRID)]
    return hash
}

private const val GRID = 12

internal val Night = Color(0xFF05060B)
internal val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** How long the list's sky takes to open into the tunnel, and back. */
private const val TUNNEL_OPENS_MS = 900
/** How long covers and their colours take to change with the song. */
internal const val SONG_FADE_MS = 700

/** What [NowPlayingBackdrop] shows. [starSpeed] is read on every frame. */
internal class BackdropState(
    val cover: ImageBitmap?,
    val album: AlbumColors?,
    val tunnel: Boolean,
    val backdrop: TunnelBackdrop,
    val dark: Boolean,
    val motion: Boolean,
    val paused: Boolean,
    val edge: EdgeLightState,
    /** The weather that the song's words bring, if any. */
    val mood: Mood?,
    val starSpeed: () -> Double,
)

/** Everything behind Now Playing. The rising stars of the list stretch into the streaks of the tunnel, and back. The [camera] moves all but the light at the edges, which would leave the screen. */
@Composable
internal fun NowPlayingBackdrop(state: BackdropState, sky: TunnelSky, modifier: Modifier = Modifier, camera: Modifier = Modifier) {
    val opening = animateFloatAsState(if (state.tunnel) 1f else 0f, tween(if (state.motion) TUNNEL_OPENS_MS else 0, easing = FastOutSlowInEasing), label = "tunnel opens")
    val open by remember { derivedStateOf { opening.value >= 1f } }
    val closed by remember { derivedStateOf { opening.value <= 0f } }
    // It would not show on a light page, and standing still it would only be dirt on the screen.
    val mood = state.mood.takeIf { state.dark && state.motion }
    val weather = moodStrength(mood)
    Box(modifier.fillMaxSize().clipToBounds()) {
        Box(Modifier.fillMaxSize().then(camera)) {
            if (!open) ArtworkBackdrop(state.cover, state.album)
            if (!closed) TunnelBackground(
                sky, state.album ?: DefaultAlbumColors, state.cover, state.backdrop, state.motion, { opening.value }, Modifier.fillMaxSize(), state.paused,
            )
            if (!open && state.dark) Starfield(
                state.album, state.motion, { state.starSpeed() * (1 + 5.0 * opening.value) },
                Modifier.fillMaxSize().graphicsLayer {
                    // The sky rushes toward the reader around the point where the tunnel ends.
                    val stage = sky.stage
                    if (!stage.isEmpty) transformOrigin = TransformOrigin((stage.left + stage.width / 2) / size.width, (stage.top + stage.height * 0.32f) / size.height)
                    // The stars step back behind the weather.
                    alpha = (1 - opening.value) * (1 - 0.65f * weather.value)
                    scaleX = 1 + 0.9f * opening.value
                    scaleY = scaleX
                },
            )
            MoodLayer(mood, { weather.value }, !state.paused, state.edge.time, Modifier.fillMaxSize())
        }
        EdgeLightLayer(state.edge, state.album ?: DefaultAlbumColors, !state.paused, state.motion, state.dark, Modifier.fillMaxSize())
    }
}

/**
 * The [cover], scaled to fill the window, blurred and darkened; crossfades when it changes.
 * Android 11 has no blur, so it falls back to a gradient of the cover's colours, as does a track without a cover.
 */
@Composable
internal fun ArtworkBackdrop(cover: ImageBitmap?, album: AlbumColors?) {
    val top = album?.let { mixOklab(Night, it.primary, 0.32f) } ?: MaterialTheme.colorScheme.surfaceContainer
    val bottom = album?.let { mixOklab(Night, it.secondary, 0.1f) } ?: MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, bottom)))) {
        if (blurSupported) Crossfade(cover, animationSpec = tween(SONG_FADE_MS), label = "backdrop") { shown ->
            if (shown != null) Box(Modifier.fillMaxSize()) {
                Image(shown, null, Modifier.fillMaxSize().scale(1.35f).blur(80.dp, BlurredEdgeTreatment.Rectangle), contentScale = ContentScale.Crop)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.75f))),
                    ),
                )
            }
        }
    }
}
