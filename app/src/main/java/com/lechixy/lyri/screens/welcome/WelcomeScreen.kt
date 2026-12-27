package com.lechixy.lyri.screens.welcome

import androidx.compose.runtime.rememberUpdatedState
import com.lechixy.lyri.screens.settings.LocalSettingsBackupActions
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.lechixy.lyri.R
import com.lechixy.lyri.components.ColoredAppText
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.TunnelWords
import com.lechixy.lyri.screens.library.LibraryViewModel
import com.lechixy.lyri.screens.nowplaying.AlbumColors
import com.lechixy.lyri.screens.nowplaying.Night
import com.lechixy.lyri.screens.nowplaying.Starfield
import com.lechixy.lyri.screens.nowplaying.animatedAlbum
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed
import com.lechixy.lyri.screens.nowplaying.rememberTunnel
import com.lechixy.lyri.screens.settings.SettingsViewModel
import com.lechixy.lyri.screens.settings.rememberNotificationSwitch
import com.lechixy.lyri.screens.settings.rememberOverlaySwitch
import com.lechixy.lyri.util.openAppInfo
import com.lechixy.lyri.util.openNotificationAccess
import com.lechixy.lyri.util.openOwnNotifications
import kotlinx.coroutines.delay

/** The tour's pages in their order, each with colours of its own. */
internal enum class WelcomeStep(val tint: AlbumColors) {
    /** Aqua Splash, as the logo. */
    Hello(AlbumColors(Color(0xFF85CED1), Color(0xFFC8F2E6), Color(0xFF8FBFF2))),
    Look(AlbumColors(Color(0xFFFFB9D8), Color(0xFFFFD08A), Color(0xFFD9B8FF))),
    Access(AlbumColors(Color(0xFF9BE8C8), Color(0xFF9FCAF5), Color(0xFFD5F5A8))),
    /** What Lyri does while another app is open. */
    Elsewhere(AlbumColors(Color(0xFFA9C4FF), Color(0xFFC9B6FF), Color(0xFF9BE8E4))),
    Ready(AlbumColors(Color(0xFFFFDC8F), Color(0xFFFFA9B8), Color(0xFFC9B6FF))),
}

/** The ways to show lyrics that the tour offers. */
internal enum class WelcomeLook(val tunnel: Boolean, val words: TunnelWords?) {
    List(false, null), Words(true, TunnelWords.Flying), Lines(true, TunnelWords.Lines);

    companion object {
        fun of(tunnel: Boolean, words: TunnelWords) = if (!tunnel) List else if (words == TunnelWords.Lines) Lines else Words
    }
}

/** What the tour knows about the device and the user's choices so far. */
internal data class WelcomeState(
    val hasAccess: Boolean = false,
    /** The song Lyri can see now. */
    val song: NowPlaying? = null,
    val look: WelcomeLook = WelcomeLook.List,
    val canFloat: Boolean = false,
    val floating: Boolean = false,
    /** Whether Lyri may send notifications. */
    val notifies: Boolean = false,
    /** Whether a backup of an earlier install is at hand. */
    val backupFound: Boolean = false,
    /** False while a backup is looked for or read. */
    val backupReady: Boolean = true,
    /** The looks of [SampleThemes], as far as they are loaded. */
    val styles: Map<String, ThemeStyle> = emptyMap(),
    val motion: Boolean = true,
    /** Opened again from the settings, so it can be closed at once. */
    val again: Boolean = false,
    /** Whether the system may keep the access switch from apps that no store installed. */
    val mayRestrict: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
)

internal class WelcomeActions(
    val onAccess: () -> Unit = {},
    val onAppInfo: () -> Unit = {},
    val onLook: (WelcomeLook) -> Unit = {},
    val onFloating: (Boolean) -> Unit = {},
    val onNotify: () -> Unit = {},
    val onRestore: () -> Unit = {},
    val onPickBackup: () -> Unit = {},
    val onDone: () -> Unit = {},
)

private const val LOOK_AGAIN_MS = 1_000L

/** The introduction on the first start, and whenever it is opened from the settings. */
@Composable
fun WelcomeScreen(viewModel: SettingsViewModel, library: LibraryViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val hasAccess by viewModel.hasPermission.collectAsStateWithLifecycle()
    val song by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    // Kept as it was, so nothing changes on the page while the tour fades out.
    val again = remember { viewModel.tourAgain.value }
    val themes by library.themes.collectAsStateWithLifecycle()
    val motion = rememberMotionAllowed(particles = true)
    val overlay = rememberOverlaySwitch(asksForNotifications = false) // the switch beside it does
    val notifications = rememberNotificationSwitch()
    // Only the system can take the permission back.
    val onNotify by rememberUpdatedState(if (notifications.allowed) context::openOwnNotifications else notifications.ask)
    val backup by rememberUpdatedState(LocalSettingsBackupActions.current)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        // Access may also be given beside the app, in a split screen, without leaving it.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                viewModel.checkAccess()
                delay(LOOK_AGAIN_MS)
            }
        }
    }
    val styles = remember(themes) { themes.orEmpty().filter { it.id in SampleThemes }.associate { it.id to it.style } }
    WelcomeTour(
        WelcomeState(hasAccess, song, WelcomeLook.of(rememberTunnel(settings ?: LyriSettings(), motion), (settings ?: LyriSettings()).tunnelWords), overlay.allowed, overlay.on, notifications.allowed, backup?.restoreFoundBackup != null, backup?.tourImportEnabled == true, styles, motion, again),
        remember(viewModel, context, overlay.allowed) {
            WelcomeActions(
                context::openNotificationAccess, context::openAppInfo, { viewModel.setLook(it.tunnel, it.words) }, overlay.onChange,
                onNotify = { onNotify() },
                onRestore = { backup?.restoreFoundBackup?.invoke() }, onPickBackup = { backup?.tourImport?.invoke() },
                onDone = {
                    // Whoever leaves the tour without a restore has turned the offer down.
                    val open = backup
                    if (open == null) viewModel.completeOnboarding() else open.finishStartupRestore(viewModel::completeOnboarding)
                },
            )
        },
    )
}

/** The tour itself: a picture and a few words on each page, over stars that take on the page's colours. */
@Composable
internal fun WelcomeTour(state: WelcomeState, actions: WelcomeActions, modifier: Modifier = Modifier) {
    var step by rememberSaveable { mutableStateOf(WelcomeStep.Hello) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val go = { by: Int -> step = step.moved(by) }
    val swipe = rememberPageSwipe(step) { step = it }
    // On the first page of the first start, back leaves the app as anywhere else.
    BackHandler(step != WelcomeStep.Hello || state.again) { if (step == WelcomeStep.Hello) actions.onDone() else go(-1) }

    val tint = animatedAlbum(step.tint)
    val scheme = darkColorScheme(
        primary = tint.primary, onPrimary = Night, secondary = tint.secondary, tertiary = tint.tertiary, background = Night, surface = Night,
        secondaryContainer = Color.White.copy(alpha = 0.1f), onSecondaryContainer = Color.White, onSurface = Color.White, onSurfaceVariant = Color.White.copy(alpha = 0.72f),
    )
    MaterialTheme(scheme, typography = MaterialTheme.typography) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Box(modifier.fillMaxSize().background(Night).then(swipe.modifier)) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint.secondary.copy(alpha = 0.16f), Color.Transparent, tint.primary.copy(alpha = 0.1f)))))
                Stars(step, state.motion, tint)
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ColoredAppText(colors = step.tint)
                        Spacer(Modifier.weight(1f))
                        AnimatedVisibility(step != WelcomeStep.Ready, enter = fadeIn(), exit = fadeOut()) {
                            TextButton(actions.onDone) { Text(stringResource(if (state.again) R.string.welcome_close else R.string.welcome_skip), color = Color.White.copy(alpha = 0.72f)) }
                        }
                    }
                    Pages(
                        swipe.pages, state, actions, asked, tint, { step = it }, Modifier.weight(1f).fillMaxWidth(),
                    )
                    Controls(
                        step, state, asked,
                        onBack = { go(-1) },
                        onNext = {
                            when {
                                step == WelcomeStep.Ready -> actions.onDone()
                                step == WelcomeStep.Access && !state.hasAccess -> {
                                    asked = true
                                    actions.onAccess()
                                }
                                else -> go(1)
                            }
                        },
                        onLater = { go(1) },
                        Modifier.align(Alignment.CenterHorizontally).widthIn(max = 520.dp).padding(horizontal = 24.dp, vertical = 16.dp),
                    )
                }
            }
        }
    }
}

/** The stars rush by for a moment on the way to another page. */
@Composable
private fun Stars(step: WelcomeStep, motion: Boolean, tint: AlbumColors) {
    var rushing by remember { mutableStateOf(false) }
    val seen = remember { arrayOf(step) }
    LaunchedEffect(step) {
        if (seen[0] == step) return@LaunchedEffect
        seen[0] = step
        rushing = true
        delay(320)
        rushing = false
    }
    Starfield(tint, motion, { if (rushing) 16.0 else 1.4 }, Modifier.fillMaxSize())
}

/** Pages come from the side one goes to; the picture travels further than the words. */
private fun AnimatedContentTransitionScope<WelcomeStep>.turn(motion: Boolean, share: Float): ContentTransform {
    if (!motion) return fadeIn(tween(160)) togetherWith fadeOut(tween(120))
    val side = if (targetState > initialState) 1 else -1
    return (fadeIn(tween(420, 90)) + slideInHorizontally(tween(560, easing = FastOutSlowInEasing)) { (it * share).toInt() * side })
        .togetherWith(fadeOut(tween(200)) + slideOutHorizontally(tween(420, easing = FastOutSlowInEasing)) { -(it * share).toInt() * side })
        .using(SizeTransform(clip = false))
}

@Composable
private fun Pages(pages: Transition<WelcomeStep>, state: WelcomeState, actions: WelcomeActions, asked: Boolean, tint: AlbumColors, onStep: (WelcomeStep) -> Unit, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val high = maxHeight
        val beside = maxWidth >= 720.dp || maxWidth > maxHeight
        val art = @Composable { place: Modifier ->
            pages.AnimatedContent(place.clearAndSetSemantics { }, { turn(state.motion, 0.34f) }, Alignment.Center) { page ->
                val fill = Modifier.fillMaxSize()
                when (page) {
                    WelcomeStep.Hello -> HelloArt(state.styles, state.motion, fill)
                    WelcomeStep.Access -> AccessArt(state.hasAccess, tint, state.motion, fill)
                    WelcomeStep.Look -> LookArt(state.look, tint, state.motion, fill)
                    WelcomeStep.Elsewhere -> ElsewhereArt(state.floating, state.notifies, tint, state.motion, fill)
                    WelcomeStep.Ready -> ReadyArt(state.hasAccess, tint, state.motion, fill)
                }
            }
        }
        val words = @Composable { place: Modifier ->
            pages.AnimatedContent(place, { turn(state.motion, 0.14f) }, Alignment.Center) { page ->
                WelcomePage(page, state, actions, asked, centered = !beside, onStep)
            }
        }
        if (beside) Row(Modifier.align(Alignment.Center).widthIn(max = 1180.dp).fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            art(Modifier.weight(1f).fillMaxHeight())
            words(Modifier.weight(1f).fillMaxHeight())
        } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            // A low window gives the picture less, the words need the room.
            art(Modifier.fillMaxWidth().height((high * 0.36f).coerceIn(120.dp, 300.dp)))
            words(Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun Controls(step: WelcomeStep, state: WelcomeState, asked: Boolean, onBack: () -> Unit, onNext: () -> Unit, onLater: () -> Unit, modifier: Modifier) {
    val needsAccess = step == WelcomeStep.Access && !state.hasAccess
    val label = when {
        needsAccess -> R.string.welcome_access_action
        step == WelcomeStep.Hello -> R.string.welcome_begin
        step == WelcomeStep.Ready -> R.string.welcome_start
        else -> R.string.welcome_next
    }
    Column(modifier, Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        Progress(step)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(step != WelcomeStep.Hello, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                FilledTonalIconButton(onBack, Modifier.padding(end = 12.dp).size(56.dp)) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.settings_back)) }
            }
            Button(onNext, Modifier.weight(1f).heightIn(min = 56.dp)) {
                AnimatedContent(label, transitionSpec = { fadeIn(tween(220, 60)) togetherWith fadeOut(tween(120)) }, contentAlignment = Alignment.Center, label = "action") {
                    Text(stringResource(it), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            AnimatedVisibility(needsAccess, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                TextButton(onLater, Modifier.padding(start = 8.dp).heightIn(min = 56.dp)) { Text(stringResource(R.string.welcome_later), maxLines = 1) }
            }
        }
    }
}

/** A dash for each page; the open page's is long, those behind it stay lit. */
@Composable
private fun Progress(step: WelcomeStep) {
    val steps = WelcomeStep.entries
    val description = stringResource(R.string.welcome_step, step.ordinal + 1, steps.size)
    Row(Modifier.clearAndSetSemantics { contentDescription = description }, Arrangement.spacedBy(6.dp)) {
        steps.forEach { each ->
            val open by animateFloatAsState(if (each == step) 1f else 0f, tween(360), label = "dash")
            val color by animateColorAsState(if (each <= step) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.2f), label = "dash colour")
            Box(Modifier.size(8.dp + 20.dp * open, 8.dp).background(color, CircleShape))
        }
    }
}
