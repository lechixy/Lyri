package com.lechixy.lyri.screens.nowplaying

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import com.lechixy.lyri.R
import com.lechixy.lyri.data.playback.PlaybackCommand
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.playback.positionAt
import com.lechixy.lyri.data.settings.CoverStyle
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.LyricTextSize
import com.lechixy.lyri.data.settings.TunnelBackdrop
import com.lechixy.lyri.data.settings.TunnelWords
import com.lechixy.lyri.data.settings.edgeLightLook
import com.lechixy.lyri.recording.PlayedSound
import com.lechixy.lyri.recording.VideoFile
import com.lechixy.lyri.recording.VideoRecorder
import com.lechixy.lyri.recording.soundConsent
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed
import com.lechixy.lyri.screens.nowplaying.tunnel.TunnelLyrics
import com.lechixy.lyri.screens.nowplaying.tunnel.TunnelSky
import com.lechixy.lyri.screens.nowplaying.weather.rememberWeather
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The part of the lyrics to record, in their own time. */
internal class Take(val startMs: Long, val endMs: Long) {
    /** The same in the song's time, with [beforeMs] before the first word and [afterMs] after the last one. */
    fun inSong(offsetMs: Long, durationMs: Long, beforeMs: Long = BEFORE_MS, afterMs: Long = AFTER_MS): LongRange {
        val end = endMs + offsetMs + afterMs
        return (startMs + offsetMs - beforeMs).coerceAtLeast(0)..if (durationMs > 0) end.coerceAtMost(durationMs - ENDING_MS) else end
    }
}

private const val BEFORE_MS = 1_000L
private const val AFTER_MS = 900L
/** The player would go on to the next song. */
private const val ENDING_MS = 250L
/** The cover needs a moment to be seen before it makes way for the words. */
private const val OPENING_MS = 2_200L
private const val STEP_MS = 1_000L
/** The shortest time between two of the video's pictures, a little under a sixtieth of a second. */
private const val FRAME_MS = 16L
/** How long a picture may take to be drawn into the video as well, at sixty a second. */
private const val SLOW_MS = 9f
/** Of 32767. Below this nothing was heard. */
private const val SILENCE = 24
/** A song that has stood still for so long was paused by someone, or never started. */
private const val GIVES_UP_MS = 4_000L

/** [Page] is Now Playing itself: the song, its progress and its controls with the words, but nothing of the app around them. */
internal enum class RecordLook { Page, Tunnel, Lines, One, Record }
/** The video's size in pixels. */
internal enum class RecordShape(val width: Int, val height: Int) {
    Tall(1080, 1920), Portrait(1080, 1350), Square(1080, 1080), Wide(1920, 1080);

    /** The picture's height for its width. */
    val ratio get() = height / width.toFloat()
}
/** The song's own backdrop, black, or a green that a video app can take out to put another video behind the words. */
internal enum class RecordGround { Song, Black, Green }
private enum class RecordPhase { Ready, Running, Saving, Done }

/** How the recording looks and runs. Null follows the user's settings. */
internal data class RecordOptions(
    val look: RecordLook? = null,
    val shape: RecordShape = RecordShape.Tall,
    val ground: RecordGround = RecordGround.Song,
    val textSize: LyricTextSize? = null,
    /** The cover opens the video and makes way for the first word. */
    val opening: Boolean = false,
    /** The backdrop comes closer and moves with the words. */
    val camera: Boolean = true,
    val effects: Boolean = true,
    val title: Boolean = false,
    val mark: Boolean = true,
    /** While preparing, shows what video apps cover. */
    val guide: Boolean = true,
    val earlierMs: Long = 0,
    val laterMs: Long = 0,
    /** Whether the words of [RecordLook.Page] fly in the tunnel. */
    val pageTunnel: Boolean? = null,
    val tunnelWords: TunnelWords? = null,
    /** Whether that page has its playback controls. */
    val controls: Boolean = true,
    /** Records what the music app plays, too. The system asks the user each time, and many music apps do not allow it. */
    val sound: Boolean = false,
)

/** Kept until the app ends, so that the next video starts out like the last one. */
internal var lastRecordOptions = RecordOptions()
private val RecordLook.showsSong get() = this == RecordLook.Record || this == RecordLook.Page
private val ChromaGreen = Color(0xFF00B140)

/** What the apps that show such videos lay over them, as shares of a 9:16 picture's width or height. */
private const val COVERED_TOP = 0.08f
private const val COVERED_BOTTOM = 0.2f
private const val COVERED_END = 0.14f
private const val COVERED_START = 0.055f

/** The room that stays free at the sides of a picture: left, top, right and bottom, as shares of its width and height. */
private val RecordShape.margins: List<Float> get() = when (this) {
    RecordShape.Tall -> listOf(COVERED_START, COVERED_TOP, COVERED_END, COVERED_BOTTOM)
    RecordShape.Wide -> listOf(0.06f, 0.14f, 0.06f, 0.08f)
    else -> listOf(0.07f, 0.11f, 0.07f, 0.07f)
}

/**
 * The same for the tunnel. Its words come from above and are sung in the middle of their room, which in an upright picture
 * is a little under the picture's own, so that all of them together stand in the middle. There nothing covers them.
 */
internal val RecordShape.tunnelMargins: List<Float> get() = if (this == RecordShape.Tall) listOf(0.05f, 0.14f, 0.05f, 0.06f) else margins

/**
 * Makes a video of the [take]: plays it, draws each picture of it into the file as well, and saves that in the gallery.
 * The video has the chosen shape whatever the screen's is. In 9:16 what matters stays clear of what video apps lay over it.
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
    var options by remember { mutableStateOf(lastRecordOptions.let { if (it.look == RecordLook.Tunnel && lyrics.tunnel.isEmpty()) it.copy(look = null) else it }.copy(earlierMs = 0, laterMs = 0)) }
    val look = options.look ?: if (settings.coverStyle != CoverStyle.Cover) RecordLook.Record else RecordLook.Lines
    val pageTunnel = (options.pageTunnel ?: rememberTunnel(settings, motion)) && lyrics.tunnel.isNotEmpty()
    // The record and the page have the cover in sight all the time.
    val opens = options.opening && !look.showsSong && cover != null
    val span by rememberUpdatedState(take.inSong(state.offsetMs, nowPlaying.durationMs, (if (opens) OPENING_MS else BEFORE_MS) + options.earlierMs, AFTER_MS + options.laterMs))
    val player = when (val origin = nowPlaying.origin) { is PlaybackOrigin.MediaSession -> origin.packageName }
    // Nobody is asked for a sound that does not come.
    val refused = player in settings.silentPlayers
    val withSound = options.sound && !refused
    var phase by remember { mutableStateOf(RecordPhase.Ready) }
    var consent by remember { mutableStateOf<ActivityResult?>(null) }
    var made by remember { mutableStateOf<MadeVideo?>(null) }
    TurnedDevice(options.shape == RecordShape.Wide)
    val context = LocalContext.current
    val density = LocalDensity.current
    val layer = rememberGraphicsLayer()

    fun change(to: RecordOptions) {
        options = to
        lastRecordOptions = to
    }
    val askSound = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        consent = it
        phase = RecordPhase.Running
    }
    val askMicrophone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) askSound.launch(context.soundConsent())
        else {
            change(options.copy(sound = false))
            Toast.makeText(context, R.string.record_no_microphone, Toast.LENGTH_LONG).show()
        }
    }
    fun start() {
        actions.onCommand(PlaybackCommand.Pause)
        consent = null
        if (!withSound) phase = RecordPhase.Running
        else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) askSound.launch(context.soundConsent())
        else askMicrophone.launch(Manifest.permission.RECORD_AUDIO)
    }
    /** What was recorded so far is thrown away. */
    fun cancel() {
        actions.onCommand(PlaybackCommand.Pause)
        phase = RecordPhase.Ready
    }
    BackHandler(phase != RecordPhase.Saving) { if (phase == RecordPhase.Running) cancel() else onClose() }
    // Out of sight nothing is drawn, so there would be a hole in the video.
    LifecycleStartEffect(Unit) { onStopOrDispose { if (phase == RecordPhase.Running) cancel() } }
    LaunchedEffect(phase == RecordPhase.Ready, if (phase == RecordPhase.Ready) span.first else -1) {
        fun position() = song.nowPlaying.positionAt(frameTime())
        if (phase == RecordPhase.Ready) {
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
        if (phase != RecordPhase.Running) return@LaunchedEffect
        var sound: PlayedSound? = null
        var file: VideoFile? = null
        var recorder: VideoRecorder? = null
        try {
            actions.onCommand(PlaybackCommand.Pause)
            actions.onSeek(span.first)
            sound = consent?.let { PlayedSound.open(context, it) }
            file = withContext(Dispatchers.IO) { VideoFile.create(context, listOfNotNull(nowPlaying.artist, nowPlaying.title).filter { it.isNotBlank() }.joinToString(" - ")) }
            val video = VideoRecorder(options.shape.width, options.shape.height, sound?.record, file.file.fileDescriptor)
            recorder = video
            // The player needs a moment to get there.
            delay(500)
            actions.onCommand(PlaybackCommand.Play)
            withTimeoutOrNull(GIVES_UP_MS) { while (song.nowPlaying.speed == 0f || position() !in span) delay(10) } ?: error("The player did not start")
            var still = 0L
            var before = withFrameMillis { it }
            var next = 0L
            var cost = 0f
            while (position() < span.last && still < GIVES_UP_MS) {
                val now = withFrameMillis { it }
                still = if (song.nowPlaying.speed > 0f) 0 else still + now - before
                before = now
                // A display may be faster than a video is.
                if (now < next || layer.size.width == 0) continue
                // Half the pictures at an even pace look better than as many as a slow device manages.
                val pace = if (cost > SLOW_MS) FRAME_MS * 2 else FRAME_MS
                next = maxOf(next + pace, now + pace / 2)
                val began = System.nanoTime()
                video.draw { canvas -> canvas.drawPicture(layer, options.shape, density) }
                cost += ((System.nanoTime() - began) / 1_000_000f - cost) * 0.1f
            }
            check(still < GIVES_UP_MS) { "The song stopped" }
            actions.onCommand(PlaybackCommand.Pause)
            phase = RecordPhase.Saving
            recorder = null
            val kept = file
            // Once it is complete it is kept, whatever becomes of this screen.
            withContext(NonCancellable + Dispatchers.IO) {
                video.finish()
                kept.keep()
            }
            file = null
            val silent = sound != null && video.loudest < SILENCE
            if (silent) actions.onSilentPlayer(player, true)
            made = MadeVideo(kept.uri, silent)
            phase = RecordPhase.Done
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w("RecordScreen", "No video", error)
            Toast.makeText(context, R.string.record_failed, Toast.LENGTH_LONG).show()
            actions.onCommand(PlaybackCommand.Pause)
            phase = RecordPhase.Ready
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                recorder?.abandon()
                file?.discard()
            }
            sound?.close()
        }
    }

    AlbumTheme(album, onBackdrop = true) { CompositionLocalProvider(LocalContentColor provides Color.White, LocalLyricScale provides (options.textSize ?: settings.textSize).scale, LocalRomanizedFill provides settings.romanizedFill) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
            val ready = phase == RecordPhase.Ready
            val ratio = options.shape.ratio
            val width = minOf(maxWidth, maxHeight / ratio)
            val lying = maxWidth > maxHeight
            // Beside the picture where there is room for it, else over its end, where the picture makes way if it can.
            val side = (maxWidth - width) / 2
            val beside = side >= 320.dp
            val panel = phase == RecordPhase.Ready || phase == RecordPhase.Done
            val away by animateFloatAsState(if (panel && !beside) -1f else 0f, if (motion) spring(0.9f, 260f) else snap(), label = "away")
            val wideNow by animateDpAsState(width, if (motion) spring(0.92f, 240f) else snap(), label = "width")
            val highNow by animateDpAsState(width * ratio, if (motion) spring(0.92f, 240f) else snap(), label = "height")
            val filmed = if (phase != RecordPhase.Running) Modifier else Modifier.drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }
            Box(Modifier.align(if (lying) BiasAlignment(away, 0f) else BiasAlignment(0f, away)).size(wideNow, highNow).testTag("picture"), Alignment.Center) {
                Box(Modifier.fillMaxSize().then(filmed)) { Picture(state, lyrics, settings, options, look, pageTunnel, take, span, opens && !ready, frameTime, cover, album, motion) }
                if (ready && options.guide && options.shape == RecordShape.Tall) CoveredGuide()
            }
            // The words cannot be scrolled out of the picture. While it records, a touch ends that.
            val recording = phase == RecordPhase.Running
            Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (recording) stringResource(R.string.record_stop) else null) { if (recording) cancel() })
            val room = if (beside) minOf(side, 444.dp) else if (lying) maxWidth * 0.5f else 480.dp
            AnimatedVisibility(ready, Modifier.align(if (lying) Alignment.CenterEnd else Alignment.BottomCenter), fadeIn(tween(220)), fadeOut(tween(160))) {
                Panel(options.copy(look = look, pageTunnel = pageTunnel, sound = withSound), refused, settings, lyrics.tunnel.isNotEmpty(), cover != null, span, album.primary, Modifier.widthIn(max = room).heightIn(max = if (lying) maxHeight else maxHeight * 0.6f), { change(it.copy(sound = options.sound)) }, {
                    change(options.copy(sound = it))
                    if (it && refused) actions.onSilentPlayer(player, false)
                }, onClose, { start() })
            }
            made?.let {
                AnimatedVisibility(phase == RecordPhase.Done, Modifier.align(if (lying) Alignment.CenterEnd else Alignment.BottomCenter), fadeIn(tween(220)), fadeOut(tween(160))) {
                    MadePanel(it, span, album.primary, Modifier.widthIn(max = room), onClose) { phase = RecordPhase.Ready }
                }
            }
        }
    } }
}

/** A video in the gallery; [silent] if the music app let none of its sound be recorded. */
private class MadeVideo(val uri: Uri, val silent: Boolean)

/** Draws what the screen last showed of the picture, at the video's own size. */
private fun android.graphics.Canvas.drawPicture(layer: GraphicsLayer, shape: RecordShape, density: Density) {
    val scale = shape.width / layer.size.width.toFloat()
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(this), Size(shape.width.toFloat(), shape.height.toFloat())) {
        drawRect(Color.Black)
        scale(scale, scale, Offset.Zero) { drawLayer(layer) }
    }
}

private fun Modifier.panel(accent: Color): Modifier {
    val shape = RoundedCornerShape(28.dp)
    return safeDrawingPadding().padding(12.dp).border(1.dp, accent.copy(alpha = 0.28f), shape).clip(shape).background(mixOklab(Night, accent, 0.2f).copy(alpha = 0.96f))
}

/** What can be done with the video that was made. */
@Composable
private fun MadePanel(made: MadeVideo, span: LongRange, accent: Color, modifier: Modifier, onClose: () -> Unit, onAgain: () -> Unit) = Column(
    modifier.panel(accent).padding(16.dp), Arrangement.spacedBy(10.dp),
) {
    val context = LocalContext.current
    fun open(intent: Intent) = try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.record_no_app, Toast.LENGTH_SHORT).show()
    }
    Text(stringResource(R.string.record_saved), style = lyricTextStyle(19.sp, 700))
    Text(
        if (made.silent) stringResource(R.string.record_silent, formatTime(span.first)) else stringResource(R.string.record_saved_where),
        color = LocalContentColor.current.copy(alpha = 0.74f), style = lyricTextStyle(13.5.sp, 520).copy(letterSpacing = 0.em, lineHeight = 1.4.em),
    )
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Button({
            val send = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, made.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(null, made.uri)
            open(Intent.createChooser(send, null))
        }, Modifier.weight(1f)) { Text(stringResource(R.string.action_share)) }
        FilledTonalButton({ open(Intent(Intent.ACTION_VIEW).setDataAndType(made.uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }, Modifier.weight(1f)) { Text(stringResource(R.string.record_watch)) }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        TextButton(onAgain) { Text(stringResource(R.string.record_again)) }
        TextButton(onClose) { Text(stringResource(R.string.action_close)) }
    }
}

/** Lies the device down while it is [lying]; larger screens stay as they are held. */
@Composable
private fun TurnedDevice(lying: Boolean) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity, lying) {
        val before = activity.requestedOrientation
        if (lying) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { if (lying) activity.requestedOrientation = before }
    }
}

/** What video apps lay over an upright picture. */
@Composable
private fun CoveredGuide() = Canvas(Modifier.fillMaxSize()) {
    val wide = minOf(size.width, size.height * 9 / 16)
    val high = wide * 16 / 9
    val left = (size.width - wide) / 2
    val top = (size.height - high) / 2
    val clear = Rect(left + wide * COVERED_START, top + high * COVERED_TOP, left + wide * (1 - COVERED_END), top + high * (1 - COVERED_BOTTOM))
    val round = CornerRadius(14.dp.toPx())
    clipPath(Path().apply { addRoundRect(RoundRect(clear, round)) }, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.34f)) }
    drawRoundRect(Color.White.copy(alpha = 0.6f), clear.topLeft, clear.size, round, Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 7.dp.toPx()))))
}

@Composable
private fun Panel(
    options: RecordOptions, refused: Boolean, settings: LyriSettings, tunnel: Boolean, cover: Boolean, span: LongRange, accent: Color, modifier: Modifier,
    onOptions: (RecordOptions) -> Unit, onSound: (Boolean) -> Unit, onClose: () -> Unit, onStart: () -> Unit,
) {
    Column(modifier.panel(accent)) {
        val quiet = LocalContentColor.current.copy(alpha = 0.74f)
        val small = lyricTextStyle(13.5.sp, 520).copy(letterSpacing = 0.em, lineHeight = 1.4.em)
        val scroll = rememberScrollState()
        val face = mixOklab(Night, accent, 0.2f)
        // The end fades while there is more below.
        val fade = Modifier.drawWithContent {
            drawContent()
            val more = ((scroll.maxValue - scroll.value) / 60.dp.toPx()).coerceIn(0f, 1f)
            if (more > 0f) drawRect(Brush.verticalGradient(listOf(face.copy(alpha = 0f), face.copy(alpha = more)), size.height - 64.dp.toPx(), size.height))
        }
        Column(Modifier.weight(1f, fill = false).then(fade).verticalScroll(scroll).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp), Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.record_screen), style = lyricTextStyle(19.sp, 700))
            Text(stringResource(R.string.record_hint), color = quiet, style = small)
            Choices {
                fun choose(look: RecordLook) = onOptions(options.copy(look = look))
                Choice(stringResource(R.string.record_look_page), options.look == RecordLook.Page, accent, icon = R.drawable.ic_song_info) { choose(RecordLook.Page) }
                Choice(stringResource(R.string.record_look_tunnel), options.look == RecordLook.Tunnel, accent, tunnel, R.drawable.ic_tunnel) { choose(RecordLook.Tunnel) }
                Choice(stringResource(R.string.record_look_lines), options.look == RecordLook.Lines, accent, icon = R.drawable.ic_timing_line) { choose(RecordLook.Lines) }
                Choice(stringResource(R.string.record_look_one), options.look == RecordLook.One, accent, icon = R.drawable.ic_line_one) { choose(RecordLook.One) }
                Choice(stringResource(R.string.cover_style_vinyl), options.look == RecordLook.Record, accent, icon = R.drawable.ic_record) { choose(RecordLook.Record) }
            }
            if (options.look == RecordLook.Page) {
                BubbleTitle(R.string.record_words)
                Choices {
                    Choice(stringResource(R.string.record_words_tunnel), options.pageTunnel == true, accent, tunnel) { onOptions(options.copy(pageTunnel = true)) }
                    Choice(stringResource(R.string.record_words_list), options.pageTunnel != true, accent) { onOptions(options.copy(pageTunnel = false)) }
                }
                SwitchRow(stringResource(R.string.record_controls), options.controls) { onOptions(options.copy(controls = it)) }
            }
            if (options.look == RecordLook.Tunnel || options.look == RecordLook.Page && options.pageTunnel == true) {
                BubbleTitle(R.string.settings_tunnel_words)
                Choices { TunnelWords.entries.forEach { words ->
                    Choice(stringResource(words.label), (options.tunnelWords ?: settings.tunnelWords) == words, accent) { onOptions(options.copy(tunnelWords = words)) }
                } }
            }
            BubbleTitle(R.string.card_shape)
            Choices {
                for ((form, name, icon) in listOf(
                    Triple(RecordShape.Tall, R.string.record_shape_tall, R.drawable.ic_frame_tall), Triple(RecordShape.Wide, R.string.record_shape_wide, R.drawable.ic_frame_wide),
                    Triple(RecordShape.Portrait, R.string.record_shape_portrait, R.drawable.ic_frame_portrait), Triple(RecordShape.Square, R.string.record_shape_square, R.drawable.ic_frame_square),
                )) Choice(stringResource(name), options.shape == form, accent, icon = icon) { onOptions(options.copy(shape = form)) }
            }
            BubbleTitle(R.string.card_ground)
            Choices {
                for ((ground, name) in listOf(RecordGround.Song to R.string.record_ground_song, RecordGround.Black to R.string.record_ground_black, RecordGround.Green to R.string.record_ground_green))
                    Choice(stringResource(name), options.ground == ground, accent) { onOptions(options.copy(ground = ground)) }
            }
            if (options.ground == RecordGround.Green) Text(stringResource(R.string.record_green_note), Modifier.padding(horizontal = 8.dp), quiet, style = small)
            BubbleTitle(R.string.settings_text_size)
            Choices { LyricTextSize.entries.forEach { size ->
                Choice(stringResource(size.label), (options.textSize ?: settings.textSize) == size, accent) { onOptions(options.copy(textSize = size)) }
            } }
            Column {
                if (cover && options.look?.showsSong != true) SwitchRow(stringResource(R.string.record_opening), options.opening) { onOptions(options.copy(opening = it)) }
                if (options.ground != RecordGround.Green) SwitchRow(stringResource(R.string.record_camera), options.camera) { onOptions(options.copy(camera = it)) }
                SwitchRow(stringResource(R.string.record_effects), options.effects) { onOptions(options.copy(effects = it)) }
                if (options.look?.showsSong != true) SwitchRow(stringResource(R.string.record_title), options.title) { onOptions(options.copy(title = it)) }
                SwitchRow(stringResource(R.string.record_mark), options.mark) { onOptions(options.copy(mark = it)) }
                if (options.shape == RecordShape.Tall) SwitchRow(stringResource(R.string.record_guide), options.guide) { onOptions(options.copy(guide = it)) }
            }
            SwitchRow(stringResource(R.string.record_sound), options.sound, onSound)
            if (refused) Text(stringResource(R.string.record_refused), Modifier.padding(horizontal = 8.dp), quiet, style = small)
            Text(
                if (options.sound) stringResource(R.string.record_sound_note) else stringResource(R.string.record_span, formatTime(span.first), formatTime(span.last)),
                Modifier.padding(horizontal = 8.dp), quiet, style = small,
            )
            BubbleTitle(R.string.record_part)
            Stepper(stringResource(R.string.record_from), formatTime(span.first), { onOptions(options.copy(earlierMs = options.earlierMs + STEP_MS)) }.takeIf { span.first > 0 }) {
                onOptions(options.copy(earlierMs = options.earlierMs - STEP_MS))
            }
            Stepper(stringResource(R.string.record_to), formatTime(span.last), { onOptions(options.copy(laterMs = options.laterMs - STEP_MS)) }.takeIf { options.laterMs > 0 }) {
                onOptions(options.copy(laterMs = options.laterMs + STEP_MS))
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) {
            TextButton(onClose) { Text(stringResource(R.string.action_close)) }
            Button(onStart) { Text(stringResource(R.string.record_start)) }
        }
    }
}

private val LyricTextSize.label: Int get() = when (this) {
    LyricTextSize.Small -> R.string.text_size_small
    LyricTextSize.Normal -> R.string.text_size_normal
    LyricTextSize.Large -> R.string.text_size_large
    LyricTextSize.ExtraLarge -> R.string.text_size_extra_large
}

/** A time that is moved a second at a time; null where it cannot go further back. */
@Composable
private fun Stepper(label: String, time: String, onLess: (() -> Unit)?, onMore: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), style = lyricTextStyle(13.sp, 600))
    IconButton({ onLess?.invoke() }, enabled = onLess != null) { Icon(painterResource(R.drawable.ic_remove), stringResource(R.string.record_a_second_back, label)) }
    Text(time, style = lyricTextStyle(14.sp, 680).copy(fontFeatureSettings = "tnum"))
    IconButton(onMore) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.record_a_second_on, label)) }
}

/** The song in its [look]. All that matters stays inside a picture of the chosen shape in the middle of the box; with [opening] the cover comes first. */
@Composable
private fun Picture(
    state: NowPlayingUiState.Playing, lyrics: LyricsUiState.Timed, settings: LyriSettings, options: RecordOptions, look: RecordLook, pageTunnel: Boolean,
    take: Take, span: LongRange, opening: Boolean, frameTime: () -> Long, cover: Cover?, album: AlbumColors, motion: Boolean,
) = BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
    val nowPlaying = state.nowPlaying
    val paused = nowPlaying.speed == 0f
    val position = { nowPlaying.positionAt(frameTime()) - state.offsetMs }
    val words = remember(lyrics.rows) { wordStarts(lyrics.rows) }
    val mood = remember(lyrics.rows) { songMood(lyrics.rows) }
    val pulse = { wordPulse(words, position()) }
    val sky = remember { TunnelSky() }
    val tunnelWords = options.tunnelWords ?: settings.tunnelWords
    // The picture in the middle, less what is laid over it.
    val ratio = options.shape.ratio
    val width = minOf(maxWidth, maxHeight / ratio)
    val height = width * ratio
    val margins = options.shape.margins
    val start = (maxWidth - width) / 2 + width * margins[0]
    val top = (maxHeight - height) / 2 + height * margins[1]
    val end = (maxWidth - width) / 2 + width * margins[2]
    val bottom = (maxHeight - height) / 2 + height * margins[3]
    val flown = options.shape.tunnelMargins
    val tunnelRoom = PaddingValues(
        (maxWidth - width) / 2 + width * flown[0], (maxHeight - height) / 2 + height * flown[1], (maxWidth - width) / 2 + width * flown[2], (maxHeight - height) / 2 + height * flown[3],
    )
    val wide = maxWidth - start - end
    val high = maxHeight - top - bottom
    val pageRoom = PageRoom(options.shape == RecordShape.Wide, options.controls, wide, high)
    val stage = with(LocalDensity.current) {
        if (look == RecordLook.Page) return@with pageRoom.words.translate(start, top).let { Rect(it.left.toPx(), it.top.toPx(), it.right.toPx(), it.bottom.toPx()) }
        val left = (maxWidth - width) / 2
        val head = (maxHeight - height) / 2
        Rect((left + width * flown[0]).toPx(), (head + height * flown[1]).toPx(), (left + width * (1 - flown[2])).toPx(), (head + height * (1 - flown[3])).toPx())
    }
    SideEffect { sky.stage = stage }
    val tunnel = look == RecordLook.Tunnel || look == RecordLook.Page && pageTunnel
    // On the page it is as quiet as beside the song's details everywhere.
    val edge = EdgeLightState(settings.edgeLightLook, bare = look != RecordLook.Page, frameTime, pulse)
    val moves = options.camera && motion
    val weather = rememberWeather(settings)
    // Not in front of a plain ground, which has no weather either.
    val onCover = weather.cover(mood.takeIf { settings.songMood && options.ground != RecordGround.Green && (options.ground != RecordGround.Black || tunnel) })
    val near = Modifier.fillMaxSize().graphicsLayer {
        if (!moves) return@graphicsLayer
        val along = ((position() + state.offsetMs - span.first).toFloat() / (span.last - span.first).coerceAtLeast(1)).coerceIn(0f, 1f)
        scaleX = 1 + 0.12f * along + 0.022f * pulse()
        scaleY = scaleX
    }
    when {
        options.ground == RecordGround.Green -> Box(Modifier.fillMaxSize().background(ChromaGreen))
        options.ground == RecordGround.Black && !tunnel -> Box(Modifier.fillMaxSize().background(Color.Black)) { EdgeLightLayer(edge, album, !paused, motion, true, Modifier.fillMaxSize()) }
        else -> NowPlayingBackdrop(
            BackdropState(
                cover?.image, album.takeIf { cover != null }, tunnel, if (options.ground == RecordGround.Black) TunnelBackdrop.Amoled else settings.tunnelBackdrop, dark = true, motion, paused,
                edge, mood.takeIf { settings.songMood }, weather,
            ) { if (paused) PAUSED_STARS else if (tunnel || !settings.starSync) 1.0 else starSpeed(lyrics.rows, position()) },
            sky, camera = near,
        )
    }
    // How much of the cover still shows before the first word.
    val opens by animateFloatAsState(if (opening) 1f else 0f, tween(260), label = "opening")
    val before = { opens * ((take.startMs - position() - 120) / 480f).coerceIn(0f, 1f) }
    val particles = settings.particles && options.effects
    Crossfade(look, Modifier.fillMaxSize().graphicsLayer {
        val covered = before()
        if (covered > 0f) alpha = 1 - covered
        val beat = if (moves && look != RecordLook.Page) 1 + 0.012f * pulse() else 1f
        scaleX = beat * (1 - 0.06f * covered)
        scaleY = scaleX
    }, tween(420), label = "look") { shown ->
        Box(Modifier.fillMaxSize().padding(if (shown == RecordLook.Tunnel) tunnelRoom else PaddingValues(start, top, end, bottom))) { when (shown) {
            RecordLook.Page -> {
                val pulsing = rememberCoverLook(settings.coverStyle, album, !paused, motion, frameTime, pulse, onCover) { if (nowPlaying.durationMs > 0) nowPlaying.positionAt(frameTime()).toFloat() / nowPlaying.durationMs else 0f }
                PagePicture(
                    pageRoom, nowPlaying, settings, state.offsetMs, options.controls, frameTime, album.primary,
                    cover = { radius, size -> Cover(cover?.image, radius, pulsing, size.coverAura(album, !paused, motion, frameTime, pulse, pulsing::round)) },
                ) { room ->
                    if (pageTunnel) Box(Modifier.fillMaxSize()) {
                        TunnelLyrics(lyrics.tunnel(tunnelWords), lyrics.themes, position, sky, album.primary, motion, particles, stringResource(R.string.tunnel_description), Modifier.fillMaxSize(), words = tunnelWords)
                        TranslationCaption(lyrics.rows, lyrics.translated, position, motion, Modifier.align(Alignment.BottomCenter))
                    }
                    else LyricsList(lyrics.rows, position, Modifier.fillMaxSize(), lyrics.themes, album.primary, motion, particles, room, romanized = lyrics.romanized, translated = lyrics.translated)
                }
            }
            RecordLook.Tunnel -> Box(Modifier.fillMaxSize()) {
                TunnelLyrics(lyrics.tunnel(tunnelWords), lyrics.themes, position, sky, album.primary, motion, particles, stringResource(R.string.tunnel_description), Modifier.fillMaxSize(), words = tunnelWords)
                TranslationCaption(lyrics.rows, lyrics.translated, position, motion, Modifier.align(Alignment.BottomCenter))
            }
            RecordLook.Lines -> LyricsList(
                lyrics.rows, position, Modifier.fillMaxSize(), lyrics.themes, album.primary, motion, particles, wide, romanized = lyrics.romanized, translated = lyrics.translated,
            )
            RecordLook.One -> Box(Modifier.fillMaxSize(), Alignment.CenterStart) {
                MiniLyrics(state, particles, nextLine = false, album.primary, Modifier.fillMaxWidth().height((high * 0.62f * LocalLyricScale.current).coerceAtMost(high)))
            }
            RecordLook.Record -> if (options.shape == RecordShape.Wide) Row(Modifier.fillMaxSize(), Arrangement.spacedBy(wide * 0.05f), Alignment.CenterVertically) {
                val style = settings.coverStyle.takeIf { it != CoverStyle.Cover } ?: CoverStyle.Vinyl
                val record = rememberCoverLook(style, album, !paused, motion, frameTime, pulse, onCover) { if (nowPlaying.durationMs > 0) nowPlaying.positionAt(frameTime()).toFloat() / nowPlaying.durationMs else 0f }
                Cover(cover?.image, 18.dp, record, Modifier.padding(start = wide * 0.03f).size(minOf(wide * 0.36f, high * 0.84f)).coverAura(album, !paused, motion, frameTime, pulse, record::round))
                Column(Modifier.weight(1f)) {
                    Text(nowPlaying.title, style = lyricTextStyle(24.sp, 720), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(nowPlaying.artist.orEmpty(), color = LocalContentColor.current.copy(alpha = 0.7f), style = lyricTextStyle(16.sp, 560), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    MiniLyrics(state, particles, nextLine = false, album.primary, Modifier.fillMaxWidth().height(high * 0.62f))
                }
            } else Column(Modifier.fillMaxSize(), Arrangement.Center) {
                val style = settings.coverStyle.takeIf { it != CoverStyle.Cover } ?: CoverStyle.Vinyl
                val record = rememberCoverLook(style, album, !paused, motion, frameTime, pulse, onCover) { if (nowPlaying.durationMs > 0) nowPlaying.positionAt(frameTime()).toFloat() / nowPlaying.durationMs else 0f }
                Cover(cover?.image, 18.dp, record, Modifier.padding(start = wide * 0.06f).size(minOf(wide * 0.84f, height * if (options.shape == RecordShape.Tall) 0.38f else 0.42f)).coverAura(album, !paused, motion, frameTime, pulse, record::round))
                Spacer(Modifier.height(height * 0.03f))
                Text(nowPlaying.title, style = lyricTextStyle(24.sp, 720), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(nowPlaying.artist.orEmpty(), color = LocalContentColor.current.copy(alpha = 0.7f), style = lyricTextStyle(16.sp, 560), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(height * 0.02f))
                MiniLyrics(state, particles, nextLine = false, album.primary, Modifier.fillMaxWidth().height(height * 0.19f))
            }
        } }
    }
    if (opens > 0f && cover != null) Column(
        Modifier.fillMaxSize().padding(start, top, end, bottom).graphicsLayer {
            val shown = before()
            alpha = shown
            scaleX = 1 + 0.16f * (1 - shown)
            scaleY = scaleX
        },
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        val plain = rememberCoverLook(CoverStyle.Cover, album, !paused, motion, frameTime, pulse) { 0f }
        Cover(cover.image, 22.dp, plain, Modifier.size(minOf(wide * 0.8f, high * 0.62f)).coverAura(album, !paused, motion, frameTime, pulse))
        Spacer(Modifier.height(high * 0.04f))
        Text(nowPlaying.title, style = lyricTextStyle(28.sp, 760), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(nowPlaying.artist.orEmpty(), color = LocalContentColor.current.copy(alpha = 0.74f), style = lyricTextStyle(18.sp, 600), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val head = listOfNotNull(
        stringResource(R.string.app_name).takeIf { options.mark },
        listOfNotNull(nowPlaying.title, nowPlaying.artist?.takeIf { it.isNotBlank() }).joinToString(" \u2013 ").takeIf { options.title && !look.showsSong },
    )
    if (head.isNotEmpty()) Text(
        head.joinToString("  \u00B7  "), Modifier.padding(start = start, top = (top - 30.dp).coerceAtLeast(0.dp), end = end), LocalContentColor.current.copy(alpha = 0.72f),
        style = lyricTextStyle(17.sp, 720), maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}
