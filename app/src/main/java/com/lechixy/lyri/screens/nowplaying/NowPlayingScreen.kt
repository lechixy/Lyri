package com.lechixy.lyri.screens.nowplaying

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.scale
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lechixy.lyri.R
import com.lechixy.lyri.components.LocalLyriChrome
import com.lechixy.lyri.components.LyriChrome
import com.lechixy.lyri.components.TopBarHeight
import com.lechixy.lyri.components.belowTopBar
import androidx.compose.ui.graphics.toArgb
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.favorites.FavoriteLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.findLyricLine
import com.lechixy.lyri.data.lyrics.lyricParticleSpeed
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.positionAt
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.edgeLightLook
import com.lechixy.lyri.screens.nowplaying.motion.WordHaptics
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed
import com.lechixy.lyri.screens.nowplaying.tunnel.TunnelSky
import com.lechixy.lyri.screens.settings.SettingsViewModel
import com.lechixy.lyri.util.openNotificationAccess
import kotlin.math.sqrt
import kotlin.reflect.KClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val ExpandedWidth = 840.dp

@Composable
fun NowPlayingScreen(settings: SettingsViewModel = hiltViewModel(), page: NowPlayingViewModel = hiltViewModel()) {
    val session = page.session
    val state by session.uiState.collectAsStateWithLifecycle()
    val preferences = settings.settings.collectAsStateWithLifecycle().value ?: LyriSettings()
    val search by session.search.collectAsStateWithLifecycle()
    val actions = remember(settings, page) {
        LyricsActions(
            settings::setTunnel, settings::setTunnelSlow, settings::setTunnelBackdrop, settings::setStarSync, settings::setSongInfo,
            session::send, session::seekTo, session::shiftLyrics, session::resetLyricsTiming, session::openSearch, page.favorites, page::toggleFavorite, settings::setEdgeLight, settings::setTranslate, settings::setTimeLeft,
            settings::setFullscreenInfo, settings::setCoverStyle,
        )
    }
    // The small window shows its own lyrics over the page.
    if (LocalInPip.current) return
    LifecycleResumeEffect(Unit) {
        session.onResume()
        onPauseOrDispose { }
    }
    NowPlayingContent(state, preferences, actions, onRetry = session::retry)
    search?.let { AlbumTheme(rememberCover(it.song)?.album) { LyricsSearchDialog(it, session::search, session::chooseLyrics, session::closeSearch, page.studio::open.takeIf { (state as? NowPlayingUiState.Playing)?.lyrics?.words != null }, session::useOwnLyrics) } }
    val timing by page.studio.state.collectAsStateWithLifecycle()
    timing?.let { studio ->
        val timingActions = remember(page) {
            page.studio.run { TimingActions(::line, ::pause, ::retimeFrom, ::undo, ::save, ::publish, session::send, session::seekTo, ::close) }
        }
        AlbumTheme(rememberCover(studio.song)?.album) { TimingStudioDialog(studio, (state as? NowPlayingUiState.Playing)?.nowPlaying, timingActions) }
    }
}

@Composable
internal fun NowPlayingContent(state: NowPlayingUiState, settings: LyriSettings, actions: LyricsActions, onRetry: () -> Unit) {
    AnimatedContent(
        state, Modifier.fillMaxSize(), contentKey = { it::class }, label = "now playing",
        transitionSpec = { fadeIn(tween(420, delayMillis = 80)) togetherWith fadeOut(tween(260)) },
    ) { current ->
        when (current) {
            NowPlayingUiState.NoPermission -> PermissionState()
            NowPlayingUiState.Idle -> MessageState(stringResource(R.string.now_playing_idle))
            is NowPlayingUiState.Playing -> CompositionLocalProvider(LocalLyricScale provides settings.textSize.scale) { PlayingContent(current, settings, actions, onRetry) }
        }
    }
}

@Composable
private fun PlayingContent(state: NowPlayingUiState.Playing, settings: LyriSettings, actions: LyricsActions, onRetry: () -> Unit) {
    val nowPlaying = state.nowPlaying
    val frameTime = rememberFrameClock()
    val positionProvider = { nowPlaying.positionAt(frameTime()) }
    val cover = rememberCover(nowPlaying)
    val motion = rememberMotionAllowed(particles = true)
    // While the next song's lyrics load, the page stays as it was.
    val wanted = rememberTunnel(settings, motion)
    var flyable by remember { mutableStateOf(true) }
    var timed by remember { mutableStateOf(false) }
    if (state.lyrics != LyricsUiState.Loading) {
        flyable = (state.lyrics as? LyricsUiState.Timed)?.tunnel?.isNotEmpty() == true
        timed = state.lyrics is LyricsUiState.Timed
    }
    val tunnel = wanted && flyable

    val themed = MaterialTheme.colorScheme.onSurface
    val dark = cover != null || tunnel || themed.luminance() > 0.5f
    val content = if (cover != null || tunnel) Color.White else themed
    val album = animatedAlbum(cover?.album ?: DefaultAlbumColors)
    // Without a cover on a light theme the site's pale accents would vanish.
    val accent = if (dark) album.primary else MaterialTheme.colorScheme.primary

    val words = remember(state.lyrics) { (state.lyrics as? LyricsUiState.Timed)?.let { wordStarts(it.rows) } ?: longArrayOf() }
    val mood = remember(state.lyrics) { (state.lyrics as? LyricsUiState.Timed)?.let { songMood(it.rows) } }
    val playing = nowPlaying.speed > 0f
    // Another song, or other words for it, ends the recording.
    var take by remember(nowPlaying.songKey(), (state.lyrics as? LyricsUiState.Timed)?.rows) { mutableStateOf<Take?>(null) }
    if (settings.wordHaptics && take == null) WordHaptics((state.lyrics as? LyricsUiState.Timed)?.rows, playing) { positionProvider() - state.offsetMs }
    val pulse = { wordPulse(words, positionProvider() - state.offsetMs) }
    val look = rememberCoverLook(settings.coverStyle, album, playing, motion, frameTime, pulse) { if (nowPlaying.durationMs > 0) positionProvider().toFloat() / nowPlaying.durationMs else 0f }
    val aura = Modifier.coverAura(album, playing, motion, frameTime, pulse, look::round)
    val timing = remember(nowPlaying.songKey()) { mutableStateOf(false) }

    var card by remember { mutableStateOf<LyricCardContent?>(null) }
    val sky = remember { TunnelSky() }
    val chrome = LocalLyriChrome.current
    val page = chrome ?: remember { LyriChrome() }
    // Full screen remembers on its own whether the song's details show.
    val details = if (page.fullscreen) settings.fullscreenInfo else settings.songInfo
    val edge = EdgeLightState(settings.edgeLightLook, !details, frameTime, pulse)
    val backdrop = rememberUpdatedState(BackdropState(cover?.image, album.takeIf { cover != null }, tunnel, settings.tunnelBackdrop, dark, motion, nowPlaying.speed == 0f, edge, mood.takeIf { settings.songMood }) {
        val rows = (state.lyrics as? LyricsUiState.Timed)?.rows
        if (nowPlaying.speed == 0f) PAUSED_STARS
        else if (rows == null || tunnel || !settings.starSync) 1.0 else starSpeed(rows, positionProvider() - state.offsetMs)
    })
    val controls = rememberUpdatedState(LyricsControlsState(timed, tunnel, page.fullscreen, settings, actions, accent) { page.fullscreen = it })
    DisposableEffect(page) {
        page.backdrop = { NowPlayingBackdrop(backdrop.value, sky) }
        page.actions = { LyricsControls(controls.value) }
        onDispose {
            page.backdrop = null
            page.actions = null
            page.brand = null
            page.fullscreen = false
        }
    }
    SideEffect {
        page.dark = cover != null || tunnel
        page.brand = cover?.album
        if (!tunnel) page.fullscreen = false
    }
    BackHandler(page.fullscreen) { page.fullscreen = false }

    val recorded = take
    val latest = rememberUpdatedState(state to settings)
    DisposableEffect(page, recorded) {
        if (recorded != null) page.over = {
            val (song, look) = latest.value
            RecordScreen(song, look, recorded, actions) { take = null }
        }
        onDispose { page.over = null }
    }
    // Nothing is drawn twice while the recording covers the page.
    if (recorded != null) {
        if (chrome == null) page.over?.invoke()
        return
    }

    AlbumTheme(album.takeIf { dark }, onBackdrop = cover != null || tunnel) { CompositionLocalProvider(LocalContentColor provides content) {
        if (chrome == null) NowPlayingBackdrop(backdrop.value, sky)
        // One share drives everything that full screen moves: the insets, the song and the room for the words.
        val full = animateFloatAsState(if (page.fullscreen) 1f else 0f, tween(if (motion) PANE_MS else 0, easing = FastOutSlowInEasing), label = "full screen")
        val flying = animateFloatAsState(if (tunnel) 1f else 0f, tween(if (motion) MOVE_MS else 0, easing = FastOutSlowInEasing), label = "to the tunnel")
        val reveal = rememberSongReveal(details, motion)
        val shown = { maxOf(reveal.share.value, reveal.peek.value) }
        val bar = animateFloatAsState(if (page.barOver) 1f else 0f, tween(if (motion) 260 else 0, easing = FastOutSlowInEasing), label = "bar over the page")
        val safe = WindowInsets.safeDrawing
        // The words may fill the whole screen, but the song's details keep clear of its edges and the camera.
        val insets = remember(safe) { ShrinkingInsets(safe, TopBarHeight, { 1 - full.value }) { 1 - full.value * (1 - shown()) } }
        BoxWithConstraints(Modifier.fillMaxSize().doubleTapsFullscreen(page, tunnel).windowInsetsPadding(insets).dragsSong(reveal, true, if (page.fullscreen) actions.onFullscreenInfo else actions.onSongInfo)) {
            val wide = maxWidth >= ExpandedWidth
            val songCard = rememberSongCard(nowPlaying, songIntro(settings.songIntro, details), reveal, details, motion)
            // The cover keeps its size while full screen comes and goes.
            var coverSize by remember { mutableStateOf(0.dp) }
            // The cover makes room for the title, the progress and the controls under it; on a low window it stands beside the title.
            val room = maxHeight - TopBarHeight - SongTextHeight
            var low by remember { mutableStateOf(false) }
            val fitting = if (room < 110.dp) 56.dp else minOf(maxWidth * 0.3f, maxHeight * 0.52f, 440.dp).coerceAtMost(room)
            if (coverSize == 0.dp || (!page.fullscreen && full.value == 0f)) {
                coverSize = fitting
                low = room < 110.dp
            }
            val songWidth = maxOf(coverSize, ControlsWidth)
            val onSeek = actions.onSeek.takeIf { nowPlaying.controls.seek }
            val listWidth = if (wide) rememberListWidth(state.lyrics, maxWidth - songWidth - SongStart - SongEnd - ListGap) else maxWidth
            val glidingWidth = animateDpAsState(listWidth, tween(if (motion) MOVE_MS else 0, easing = FastOutSlowInEasing), label = "list width")
            SongLayout(
                wide, reveal, shown, { flying.value }, { glidingWidth.value },
                // Beside the words it stays in the middle as the top bar goes; above them it makes way while the bar is back.
                down = { if (!wide) TopBarHeight * bar.value else if (low) 0.dp else TopBarHeight / 2 * full.value },
                song = {
                    // The cover starts under the app's name, and as much room is left below as the top bar takes above.
                    if (wide) Column(Modifier.padding(start = SongStart, end = SongEnd, bottom = if (low) 0.dp else TopBarHeight).width(songWidth).notesTouches(reveal), verticalArrangement = Arrangement.Center) {
                        if (low) Row(verticalAlignment = Alignment.CenterVertically) {
                            Cover(cover?.image, 10.dp, look, Modifier.size(coverSize).then(aura), actions.onCoverStyle)
                            Spacer(Modifier.width(14.dp))
                            TrackInfo(nowPlaying, 18.sp, 1, Modifier.weight(1f))
                        } else {
                            Cover(cover?.image, 18.dp, look, Modifier.size(coverSize).then(aura), actions.onCoverStyle)
                            Spacer(Modifier.height(28.dp))
                            TrackInfo(nowPlaying, 27.sp, 2, Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
                        }
                        Progress(nowPlaying, positionProvider, frameTime, accent, onSeek = onSeek, timeLeft = settings.timeLeft, rolling = settings.rollingDigits, onTimeLeft = actions.onTimeLeft)
                        if (!low) Spacer(Modifier.height(8.dp))
                        SongControls(nowPlaying, timed, state.offsetMs, actions, accent, timing = timing)
                    } else Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(cover?.image, 12.dp, look, Modifier.size(68.dp).then(aura), actions.onCoverStyle)
                        Spacer(Modifier.width(16.dp))
                        TrackInfo(nowPlaying, 20.sp, 1, Modifier.weight(1f))
                    }
                },
                progress = {
                    if (!wide) Column(Modifier.fillMaxWidth().notesTouches(reveal).padding(start = 20.dp, end = 20.dp, bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Progress(nowPlaying, positionProvider, frameTime, accent, onSeek = onSeek, timeLeft = settings.timeLeft, rolling = settings.rollingDigits, onTimeLeft = actions.onTimeLeft)
                        SongControls(nowPlaying, timed, state.offsetMs, actions, accent, Modifier.widthIn(max = 420.dp), timing)
                    }
                },
                lyrics = {
                    Box(Modifier.fillMaxSize()) {
                        LyricsStage(state, frameTime, settings, actions, tunnel, motion, accent, sky, onRetry, listWidth, album, { lines -> take = Take(lines.first().startMs, lines.last().endMs) }, { lines, themes, song -> card = LyricCardContent(lines, themes, song.title, song.artist, cover?.album ?: DefaultAlbumColors, cover?.image) }, Modifier.fillMaxSize())
                        // In the middle of the words: a list may be narrower than its place.
                        Box(if (tunnel) Modifier.matchParentSize() else Modifier.width(listWidth).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            PlaybackSign(nowPlaying, album, motion)
                        }
                    }
                },
            )
            SongCard(songCard, nowPlaying, cover?.image, accent, motion, Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing))
        }
        card?.let { LyricCardDialog(it) { card = null } }
    } }
}

/** In the [tunnel] a double tap on anything that is not a control enters full screen, and the next one leaves it. */
private fun Modifier.doubleTapsFullscreen(page: LyriChrome, tunnel: Boolean) =
    if (tunnel) pointerInput(page) { detectTapGestures(onDoubleTap = { page.fullscreen = !page.fullscreen }) } else this

/** Counts the touches of the song's details, without taking the touch. */
private fun Modifier.notesTouches(reveal: SongReveal) = pointerInput(reveal) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial)
            reveal.touches++
        }
    }
}

private val SongStart = 20.dp
private val SongEnd = 28.dp
/** What the title, the progress and the controls under the cover take at most. */
private val SongTextHeight = 248.dp
/** Lines longer than this wrap, so the song and its lyrics stay together in the middle of the page. */
private val WidestList = 820.dp
/** The room that a message takes in place of lyrics. */
private val MessageWidth = 460.dp

/** The room the lines of [lyrics] need, at most [available]; while the next song's load, that of the last ones. */
@Composable
private fun rememberListWidth(lyrics: LyricsUiState, available: Dp): Dp {
    val type = leadType()
    val density = LocalDensity.current
    var wanted by remember { mutableStateOf(WidestList) }
    if (lyrics != LyricsUiState.Loading) {
        val longest = remember((lyrics as? LyricsUiState.Timed)?.rows ?: (lyrics as? LyricsUiState.Plain)?.text ?: lyrics::class, type) { longestLine(lyrics, type) }
        // A little more than the text, as sung words swell.
        wanted = if (longest > 0) with(density) { (longest * 1.03f).toDp() } + 48.dp else MessageWidth
    }
    return minOf(wanted.coerceIn(MessageWidth, WidestList * maxOf(1f, LocalLyricScale.current)), available)
}

/** How long the song and the list take to find their place when the tunnel or the next song needs another one. */
private const val MOVE_MS = 620
private const val PANE_MS = 420

/** The [album]'s colours, gliding to the next song's. */
@Composable
internal fun animatedAlbum(album: AlbumColors): AlbumColors {
    val spec = tween<Color>(SONG_FADE_MS)
    val primary by animateColorAsState(album.primary, spec, label = "primary")
    val secondary by animateColorAsState(album.secondary, spec, label = "secondary")
    val tertiary by animateColorAsState(album.tertiary, spec, label = "tertiary")
    return remember(primary, secondary, tertiary) { AlbumColors(primary, secondary, tertiary) }
}

/** Frame time (`elapsedRealtime`) that only ticks while the screen is at least started. */
@Composable
internal fun rememberFrameClock(): () -> Long {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) withFrameMillis { now = SystemClock.elapsedRealtime() }
        }
    }
    return remember { { now } }
}

/** How fast the stars fly at [positionMs]: at the pace of the words of the line being sung. */
internal fun starSpeed(rows: List<LyricRow>, positionMs: Long): Double {
    val index = findLyricLine(rows.map { it.startMs }, positionMs)
    val row = rows.getOrNull(index) ?: return 1.0
    return if (positionMs < row.endMs) lyricParticleSpeed(row, positionMs, rows.getOrNull(index + 1)?.startMs) else 1.0
}

/** A track's cover and the colours taken from it. */
internal class Cover(val image: ImageBitmap, val album: AlbumColors)

/** The cover shown last, so that coming back to Now Playing starts with it. Used on the main thread only. */
private var latestCover: Pair<ArtworkKey, Cover>? = null

/** How long the last song's cover stays when the new one's has not come yet; players send it after the title. */
private const val COVER_WAIT_MS = 1_500L

@Composable
internal fun rememberCover(nowPlaying: NowPlaying): Cover? {
    val context = LocalContext.current
    // Keyed on the track's cover identity: the bitmap object is new on every pause or seek.
    val key = remember(nowPlaying) { nowPlaying.artworkKey() }
    val latest by rememberUpdatedState(nowPlaying)
    // The state keeps the last cover until the next one is ready, so the page never flashes empty between songs.
    val cover by produceState(latestCover?.takeIf { it.first == key }?.second, key) {
        if (value != null && latestCover?.first == key) return@produceState
        val song = latest
        val bitmap: Bitmap? = song.artwork ?: song.artworkUri?.let { uri ->
            val request = ImageRequest.Builder(context).data(uri).allowHardware(false).build()
            (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
        }
        if (bitmap == null) delay(COVER_WAIT_MS)
        value = bitmap?.let { withContext(Dispatchers.Default) { Cover(it.asImageBitmap(), albumColors(it.pixels()) ?: DefaultAlbumColors) } }
        latestCover = value?.let { key to it }
    }
    return cover
}

/** The cover's pixels, scaled down to about [ALBUM_PIXELS] of them. */
private fun Bitmap.pixels(): IntArray {
    val scale = minOf(1.0, sqrt(ALBUM_PIXELS / (width.toDouble() * height)))
    val readable = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
    val small = readable.scale(maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()))
    return IntArray(small.width * small.height).also { small.getPixels(it, 0, small.width, 0, 0, small.width, small.height) }
}

private data class StageKey(val song: SongKey, val kind: KClass<out LyricsUiState>)

/** The lyrics, or what is known about them. One song's words leave as the next one's arrive. */
@Composable
private fun LyricsStage(
    state: NowPlayingUiState.Playing,
    frameTime: () -> Long,
    settings: LyriSettings,
    actions: LyricsActions,
    tunnel: Boolean,
    motion: Boolean,
    accent: Color,
    sky: TunnelSky,
    onRetry: () -> Unit,
    listWidth: Dp,
    album: AlbumColors,
    onRecord: (List<LyricRow.Line>) -> Unit,
    onShare: (List<LyricRow.Line>, Map<String, ThemeStyle>, NowPlaying) -> Unit,
    modifier: Modifier,
) {
    val favorites by actions.favorites.collectAsStateWithLifecycle(emptySet())
    AnimatedContent(
        state, modifier.onGloballyPositioned { sky.stage = Rect(it.positionInRoot(), it.size.toSize()) },
        contentKey = { StageKey(it.nowPlaying.songKey(), it.lyrics::class) }, contentAlignment = Alignment.CenterStart, label = "lyrics",
        transitionSpec = {
            val arrive = fadeIn(tween(520, delayMillis = 120))
            // In the tunnel words come from its end by themselves; in the list they rise into place.
            val enter = if (tunnel || !motion) arrive else arrive + slideInVertically(tween(620, delayMillis = 80, easing = FastOutSlowInEasing)) { it / 14 }
            val leave = fadeOut(tween(300))
            (enter togetherWith if (tunnel && motion) leave + scaleOut(tween(420), targetScale = 1.35f) else leave).using(null)
        },
    ) { shown ->
        val song = shown.nowPlaying
        val offset = shown.offsetMs
        // The time in the lyrics, which the user may have moved against the song.
        val position = { song.positionAt(frameTime()) - offset }
        val onSeek = if (song.controls.seek) { lyricsMs: Long -> actions.onSeek(lyricsMs + offset) } else null
        // Timed lyrics lay out their two views themselves; anything else takes the list's place.
        Box(
            // The page asks for its full width; the content of a narrower place must be allowed less.
            if (shown.lyrics is LyricsUiState.Timed) Modifier.fillMaxSize() else Modifier.fillMaxSize().wrapContentWidth(Alignment.Start).width(listWidth),
            contentAlignment = Alignment.Center,
        ) {
            when (val lyrics = shown.lyrics) {
                LyricsUiState.Loading -> if (!tunnel) LateSkeleton(motion, position)
                is LyricsUiState.Timed -> TimedLyrics(lyrics, position, settings, tunnel, actions.onTunnelSlow, motion, accent, sky, Modifier.fillMaxSize(), listWidth, onSeek) { lines, close ->
                    val line = FavoriteLine(
                        song.title, song.artist, lines.joinToString("\n") { it.line.text }, System.currentTimeMillis(),
                        album.primary.toArgb(), album.secondary.toArgb(), album.tertiary.toArgb(),
                    )
                    PickedBar(lines.size, line.id in favorites, accent, { actions.onFavorite(line) }, { onShare(lines, lyrics.themes, song) }, { onRecord(lines) }.takeIf { song.controls.seek && song.controls.playPause }, close)
                }
                is LyricsUiState.Plain -> PlainLyrics(lyrics, accent, motion, settings.particles, Modifier.fillMaxSize())
                LyricsUiState.Instrumental -> InstrumentalStage(song.title, album, accent, song.speed > 0f, motion, frameTime)
                LyricsUiState.Missing -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CenteredText(stringResource(R.string.lyrics_missing))
                    Button(onClick = actions.onSearch) { Text(stringResource(R.string.lyrics_search)) }
                }
                is LyricsUiState.RateLimited -> {
                    val now by produceState(System.currentTimeMillis()) {
                        while (true) {
                            value = System.currentTimeMillis()
                            delay(1_000)
                        }
                    }
                    val seconds = ((lyrics.retryAt - now) / 1000).coerceAtLeast(0)
                    CenteredText(stringResource(R.string.lyrics_rate_limited, seconds))
                }
                LyricsUiState.Error -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CenteredText(stringResource(R.string.lyrics_error))
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                }
            }
        }
    }
}

/** Lyrics from the store are there at once; the loading bars show only when they take longer. */
private const val LOADING_SHOWS_MS = 350L
/** By then a song has usually had a few lines, which stand above the current one. */
private const val INTO_SONG_MS = 20_000L

@Composable
private fun LateSkeleton(motion: Boolean, position: () -> Long) {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_SHOWS_MS)
        late = true
    }
    AnimatedVisibility(late, enter = fadeIn(tween(500))) { LyricsSkeleton(motion, remember { position() > INTO_SONG_MS }, Modifier.fillMaxSize()) }
}

@Composable
private fun CenteredText(text: String) = Text(
    text, Modifier.padding(24.dp).widthIn(max = 420.dp), style = lyricTextStyle(24.sp),
    color = LocalContentColor.current.copy(alpha = 0.72f), textAlign = TextAlign.Center,
)

@Composable
private fun MessageState(text: String) {
    Box(Modifier.fillMaxSize().belowTopBar(), contentAlignment = Alignment.Center) { CenteredText(text) }
}

@Composable
private fun PermissionState() {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().belowTopBar().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.permission_title), style = lyricTextStyle(28.sp), textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.permission_body), Modifier.widthIn(max = 520.dp), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Button(onClick = { context.openNotificationAccess() }) {
            Text(stringResource(R.string.permission_action))
        }
    }
}
