package com.lechixy.lyri

import com.lechixy.lyri.components.backExit
import com.lechixy.lyri.components.backEnter
import com.lechixy.lyri.components.PageBackMotion
import com.lechixy.lyri.components.BackPage
import com.lechixy.lyri.screens.settings.StarViewModel
import com.lechixy.lyri.screens.settings.StarHost
import android.app.PictureInPictureUiState
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.view.MotionEvent
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItemColors
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.lechixy.lyri.components.KeepScreenOn
import com.lechixy.lyri.components.LocalLyriChrome
import com.lechixy.lyri.components.LyriChrome
import com.lechixy.lyri.components.navigationEnter
import com.lechixy.lyri.components.navigationExit
import com.lechixy.lyri.components.navigationPopEnter
import com.lechixy.lyri.components.navigationPopExit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lechixy.lyri.data.settings.LocalSettingsRepository
import com.lechixy.lyri.data.settings.SettingsBackupManager
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.data.settings.SettingsRepository
import com.lechixy.lyri.data.settings.ThemeMode
import com.lechixy.lyri.screens.settings.ReleaseDialogHost
import com.lechixy.lyri.screens.settings.ReleaseViewModel
import com.lechixy.lyri.screens.settings.SettingsBackupHost
import com.lechixy.lyri.screens.settings.SettingsScreen
import com.lechixy.lyri.screens.settings.SettingsViewModel
import com.lechixy.lyri.screens.welcome.TourOverApp
import com.lechixy.lyri.screens.welcome.WelcomeScreen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.lechixy.lyri.screens.library.LibraryScreen
import com.lechixy.lyri.screens.nowplaying.LocalDownloadOverMobile
import com.lechixy.lyri.screens.nowplaying.LocalInPip
import com.lechixy.lyri.screens.nowplaying.LocalLanguageDownload
import com.lechixy.lyri.screens.nowplaying.NowPlayingScreen
import com.lechixy.lyri.screens.nowplaying.tinted
import com.lechixy.lyri.screens.nowplaying.NowPlayingSession
import com.lechixy.lyri.screens.nowplaying.PictureInPicture
import com.lechixy.lyri.screens.nowplaying.PictureInPictureEffect
import com.lechixy.lyri.screens.nowplaying.PipLyrics
import com.lechixy.lyri.service.LyricsOnScreen
import com.lechixy.lyri.service.LyricsOverlayService
import com.lechixy.lyri.service.StoredReminderMemory
import com.lechixy.lyri.theme.LyriTheme
import com.lechixy.lyri.util.LanguageUtils
import kotlinx.coroutines.flow.first
import com.lechixy.lyri.components.LyriTopBar
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.serialization.Serializable

sealed interface LyriRoute {
    @Serializable data object NowPlaying : LyriRoute
    @Serializable data object Library : LyriRoute
    @Serializable data object Settings : LyriRoute
}

private enum class Destination(val route: LyriRoute, @StringRes val label: Int, @DrawableRes val icon: Int) {
    NowPlaying(LyriRoute.NowPlaying, R.string.nav_now_playing, R.drawable.ic_nav_lyrics),
    Library(LyriRoute.Library, R.string.nav_library, R.drawable.ic_nav_library),
    Settings(LyriRoute.Settings, R.string.nav_settings, R.drawable.ic_nav_settings),
}

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var settingsBackup: SettingsBackupManager
    private val settingsViewModel: SettingsViewModel by viewModels()
    @Inject lateinit var session: NowPlayingSession
    @Inject lateinit var lyricsOnScreen: LyricsOnScreen
    private lateinit var pip: PictureInPicture

    @Inject lateinit var reminders: StoredReminderMemory

    /** Set when a notification opens the app, until its lyrics are on the page. */
    internal var toLyrics by mutableStateOf(false)

    private fun open(intent: Intent) {
        if (intent.action != ACTION_LYRICS) return
        toLyrics = true
        // Whoever takes the offer up does not mind it.
        reminders.update { it.copy(swipes = 0) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
    }

    override fun onStart() {
        super.onStart()
        lyricsOnScreen.app.value = true
    }

    override fun onStop() {
        lyricsOnScreen.app.value = false
        super.onStop()
    }

    companion object {
        private const val ACTION_LYRICS = "com.lechixy.lyri.LYRICS"

        /** Opens the app at the lyrics of the playing song. */
        fun lyrics(context: Context): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_LYRICS).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    /** Called for each touch on the window, whatever it lands on. */
    internal var onTouch: (() -> Unit)? = null

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) onTouch?.invoke()
        return super.dispatchTouchEvent(event)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        pip.onLeave()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip.onModeChanged(isInPictureInPictureMode)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    override fun onPictureInPictureUiStateChanged(pipState: PictureInPictureUiState) {
        super.onPictureInPictureUiStateChanged(pipState)
        if (Build.VERSION.SDK_INT >= 35 && pipState.isTransitioningToPip) pip.onEntering()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { settingsViewModel.settings.value == null }
        enableEdgeToEdge()
        // enableEdgeToEdge() asks the system for a dark scrim behind its navigation bar; the page shows through instead.
        window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        pip = PictureInPicture(this, session)
        if (savedInstanceState == null) open(intent)
        lifecycleScope.launch {
            // Each time the app opens: the language may have changed in the system's settings.
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val language = LanguageUtils.getCurrentAppLanguage(this@MainActivity)
                if (settingsRepository.get(SettingsKeys.APP_LANGUAGE).first() != language) settingsRepository.set(SettingsKeys.APP_LANGUAGE, language)
            }
        }
        lifecycleScope.launch {
            // Each time the app opens: the overlay closes itself after a while without music.
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                settingsRepository.get(SettingsKeys.OVERLAY).collect { if (it) LyricsOverlayService.start(this@MainActivity) }
            }
        }
        setContent {
            val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
            val current = settings ?: return@setContent
            val dark = when (current.themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark, ThemeMode.Amoled -> true
            }
            LyriTheme(darkTheme = dark, amoled = current.themeMode == ThemeMode.Amoled, dynamicColor = current.dynamicColor) {
                val download by session.languageDownload.collectAsStateWithLifecycle(null)
                CompositionLocalProvider(LocalSettingsRepository provides settingsRepository, LocalInPip provides pip.shown, LocalLanguageDownload provides download, LocalDownloadOverMobile provides session::downloadOverMobile) {
                    val again by settingsViewModel.tourAgain.collectAsStateWithLifecycle()
                    // The app is where it was left when a repeated tour ends.
                    val pages = rememberSaveableStateHolder()
                    WindowBackground()
                    SettingsBackupHost(settingsBackup, onTour = !current.onboardingDone) { restorePending ->
                        TourOverApp(
                            !current.onboardingDone || again,
                            tour = {
                                LightBarIcons(dark = true)
                                WelcomeScreen(settingsViewModel)
                            },
                            app = { pages.SaveableStateProvider("app") { LyriApp(pip, lyricsOnScreen, restorePending) } },
                        )
                    }
                }
            }
        }
    }
}

/** How long the top bar stays after a touch in full screen. */
private const val BAR_STAYS_MS = 3_000L

@Composable
private fun LyriApp(pip: PictureInPicture, lyricsOnScreen: LyricsOnScreen, restorePending: Boolean, playback: PlaybackViewModel = hiltViewModel(), releases: ReleaseViewModel = hiltViewModel(), star: StarViewModel = hiltViewModel()) {
    val playing by playback.playing.collectAsStateWithLifecycle()
    KeepScreenOn(playing)
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val current = backStackEntry?.destination
    val chrome = remember { LyriChrome() }
    val onNowPlaying = current?.hasRoute(LyriRoute.NowPlaying::class) == true
    val fullscreen = chrome.fullscreen && onNowPlaying
    val dark = chrome.dark && chrome.backdrop != null && onNowPlaying
    val bar by rememberTouchedLately(fullscreen)
    val covered = chrome.over != null && onNowPlaying
    HideSystemBars(fullscreen || covered)
    SideEffect { chrome.barOver = fullscreen && (bar || chrome.holdsBar) }
    if (onNowPlaying) {
        PictureInPictureEffect(pip)
        // Not started and stopped: the system may take ten seconds to stop an activity that was left.
        LifecycleResumeEffect(lyricsOnScreen) {
            lyricsOnScreen.value.value = true
            onPauseOrDispose { lyricsOnScreen.value.value = false }
        }
    }
    LightBarIcons(dark)

    val activity = LocalActivity.current as? MainActivity
    LaunchedEffect(activity?.toLyrics, backStackEntry != null) {
        if (activity?.toLyrics != true || backStackEntry == null) return@LaunchedEffect
        activity.toLyrics = false
        if (!onNowPlaying) navController.navigate(LyriRoute.NowPlaying) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigation = rememberNavigationSuiteScaffoldState()
    LaunchedEffect(fullscreen || covered) { if (fullscreen || covered) navigation.hide() else navigation.show() }

    val releaseDialogs by releases.dialogs.collectAsStateWithLifecycle()
    // One question at a time: what is new waits for the offer to restore a backup.
    if (!restorePending) releaseDialogs.firstOrNull()?.let { ReleaseDialogHost(it, releases::dismiss) }
    // Never over lyrics that are running.
    StarHost(star, free = !restorePending && releaseDialogs.isEmpty() && !pip.shown && !fullscreen && !covered && !(playing && onNowPlaying))

    CompositionLocalProvider(LocalLyriChrome provides chrome) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Backdrop(chrome, onNowPlaying)
            val item = if (dark) darkItemColors(chrome.brand?.primary ?: Color.White) else NavigationSuiteDefaults.itemColors()
            NavigationSuiteScaffold(
                state = navigation,
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground,
                navigationSuiteColors = NavigationSuiteDefaults.colors(
                    navigationBarContainerColor = Color.Transparent, navigationRailContainerColor = Color.Transparent,
                ),
                navigationSuiteItems = {
                    Destination.entries.forEach { destination ->
                        item(
                            selected = current?.hasRoute(destination.route::class) == true,
                            onClick = {
                                // The open tab again leads from a page inside it back to its own page.
                                if (current?.hasRoute(destination.route::class) == true) chrome.onBack?.invoke()
                                else navController.navigate(destination.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                            // A little tighter than the default, so the longest label keeps a margin in the rail.
                            label = { Text(stringResource(destination.label), fontSize = 11.sp, letterSpacing = 0.sp, maxLines = 1) },
                            colors = item,
                        )
                    }
                },
            ) {
                // Screens draw edge to edge and pad with belowTopBar().
                Box(Modifier.fillMaxSize()) {
                    PageBackMotion(navController) {
                        NavHost(
                            navController, startDestination = LyriRoute.NowPlaying,
                            enterTransition = { navigationEnter() },
                            exitTransition = { navigationExit() },
                            popEnterTransition = { navigationPopEnter() },
                            popExitTransition = { navigationPopExit() },
                            predictivePopEnterTransition = { _ -> backEnter() },
                            predictivePopExitTransition = { _ -> backExit() },
                        ) {
                            composable<LyriRoute.NowPlaying> { BackPage { NowPlayingScreen() } }
                            composable<LyriRoute.Library> { BackPage { LibraryScreen() } }
                            composable<LyriRoute.Settings> { BackPage { SettingsScreen(releases) } }
                        }
                    }
                    AnimatedVisibility(
                        !covered && (!fullscreen || bar || chrome.holdsBar),
                        enter = fadeIn(tween(220)) + slideInVertically(tween(260)) { -it / 4 }, exit = fadeOut(tween(180)) + slideOutVertically(tween(260)) { -it / 4 },
                    ) {
                        LyriTopBar(brand = if (onNowPlaying) chrome.brand else null, actions = if (onNowPlaying) chrome.actions else null)
                    }
                }
            }
            if (covered) chrome.over?.invoke()
            if (pip.shown) PipLyrics(pip.session)
        }
    }
}

/** The open page's backdrop over the whole window; it comes and goes at the pace of the tabs. */
@Composable
private fun Backdrop(chrome: LyriChrome, visible: Boolean) {
    var last by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val content = chrome.backdrop
    SideEffect { if (content != null) last = content }
    AnimatedVisibility(
        visible && content != null,
        enter = fadeIn(tween(320, easing = FastOutSlowInEasing)), exit = fadeOut(tween(220, easing = FastOutSlowInEasing)),
    ) { (content ?: last)?.invoke() }
}

/** True for a while after each touch while [watching]. */
@Composable
private fun rememberTouchedLately(watching: Boolean): State<Boolean> {
    val lately = remember { mutableStateOf(false) }
    val view = LocalView.current
    val touches = remember { mutableIntStateOf(0) }
    val activity = LocalActivity.current as? MainActivity
    val exploring = remember(view) { (view.context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager).isTouchExplorationEnabled }
    DisposableEffect(activity, watching) {
        activity?.onTouch = if (watching) ({ touches.intValue++ }) else null
        onDispose { activity?.onTouch = null }
    }
    LaunchedEffect(watching, touches.intValue) {
        if (!watching) {
            // The tap that left full screen must not bring the bar back into the next one.
            lately.value = false
            touches.intValue = 0
            return@LaunchedEffect
        }
        // Someone exploring by touch cannot tap to reveal what they cannot find, so the bar stays for them.
        lately.value = exploring || touches.intValue > 0
        if (exploring) return@LaunchedEffect
        delay(BAR_STAYS_MS)
        lately.value = false
        touches.intValue = 0
    }
    return lately
}

@Composable
internal fun HideSystemBars(hidden: Boolean) {
    val view = LocalView.current
    val window = LocalActivity.current?.window ?: return
    LaunchedEffect(window, hidden) {
        WindowCompat.getInsetsController(window, view).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hidden) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/** The window takes on the chosen theme, which may differ from the system's, wherever the pages leave it uncovered. */
@Composable
private fun WindowBackground() {
    val window = LocalActivity.current?.window ?: return
    val color = MaterialTheme.colorScheme.background.toArgb()
    LaunchedEffect(window, color) { window.setBackgroundDrawable(color.toDrawable()) }
}

/** Light icons in the system's bars over a dark backdrop, whatever the theme. */
@Composable
private fun LightBarIcons(dark: Boolean) {
    val view = LocalView.current
    val window = LocalActivity.current?.window ?: return
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f && !dark
    // The activity sets the icons by the system's theme again on every configuration change.
    val configuration = LocalConfiguration.current
    LaunchedEffect(window, light, configuration) {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}

@Composable
private fun darkItemColors(accent: Color): NavigationSuiteItemColors {
    val open = tinted(accent)
    val quiet = tinted(accent, 0.15f).copy(alpha = 0.68f)
    val mark = accent.copy(alpha = 0.26f)
    return NavigationSuiteDefaults.itemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(open, open, mark, quiet, quiet),
        navigationRailItemColors = NavigationRailItemDefaults.colors(open, open, mark, quiet, quiet),
    )
}
