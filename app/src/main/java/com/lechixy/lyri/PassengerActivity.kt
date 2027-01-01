package com.lechixy.lyri

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lechixy.lyri.components.KeepScreenOn
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.SettingsRepository
import com.lechixy.lyri.screens.nowplaying.NowPlayingSession
import com.lechixy.lyri.screens.nowplaying.Stage
import com.lechixy.lyri.service.LyricsOnScreen
import com.lechixy.lyri.theme.LyriTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.delay

/** How long the close button stays after the view opens and after each tap. */
private const val CLOSE_STAYS_MS = 4_000L

/** The stage in landscape for whoever sits beside the driver. The screen stays on while a song plays. */
@AndroidEntryPoint
class PassengerActivity : AppCompatActivity() {
    @Inject lateinit var session: NowPlayingSession
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var onScreen: LyricsOnScreen

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val state by session.uiState.collectAsStateWithLifecycle()
            val look by settings.settings.collectAsStateWithLifecycle(LyriSettings())
            var lit by remember { mutableStateOf(true) }
            KeepScreenOn(lit)
            HideSystemBars(true)
            LyriTheme(darkTheme = true) { PassengerView(::finish) { Stage(state, look) { lit = it } } }
        }
    }

    override fun onStart() {
        super.onStart()
        onScreen.stage.value = true
    }

    override fun onStop() {
        onScreen.stage.value = false
        super.onStop()
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, PassengerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}

/** [stage] with a close button that comes with a tap. */
@Composable
internal fun PassengerView(onClose: () -> Unit, stage: @Composable () -> Unit) {
    val context = LocalContext.current
    // Someone exploring by touch cannot tap to reveal what they cannot find, so the button stays for them.
    val exploring = remember(context) { context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled }
    var taps by remember { mutableIntStateOf(0) }
    var closable by remember { mutableStateOf(true) }
    LaunchedEffect(taps) {
        closable = true
        if (exploring) return@LaunchedEffect
        delay(CLOSE_STAYS_MS)
        closable = false
    }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { taps++ } }) {
        stage()
        AnimatedVisibility(closable, Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(12.dp), enter = fadeIn(), exit = fadeOut()) {
            FilledTonalIconButton(onClose) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_close)) }
        }
    }
}
