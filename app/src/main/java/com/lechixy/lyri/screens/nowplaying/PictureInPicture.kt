package com.lechixy.lyri.screens.nowplaying

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lechixy.lyri.R
import com.lechixy.lyri.data.playback.PlaybackCommand
import com.lechixy.lyri.data.playback.PlaybackControls
import com.lechixy.lyri.data.settings.LocalSettingsRepository
import com.lechixy.lyri.data.settings.SettingsKeys

/** Whether the activity is a small window now, or about to become one. */
val LocalInPip = compositionLocalOf { false }

private const val ACTION_COMMAND = "com.lechixy.lyri.PIP_COMMAND"
private const val EXTRA_COMMAND = "command"

/** Turns [activity] into a small window with the lyrics when the user leaves it, as the Kicker player does. */
class PictureInPicture(private val activity: ComponentActivity, val session: NowPlayingSession) {
    var shown by mutableStateOf(false)
        private set
    private val supported = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    private var ready = false
    private var params = PictureInPictureParams.Builder().build()

    fun onEntering() {
        shown = true
    }

    fun onModeChanged(inPip: Boolean) {
        shown = inPip
    }

    /** Android 11 has no way to enter by itself. */
    fun onLeave() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && ready && supported) attempt { activity.enterPictureInPictureMode(params) }
    }

    /** [ready] when leaving the app now should leave the small window behind. */
    internal fun update(ready: Boolean, playing: Boolean, controls: PlaybackControls) {
        if (!supported || activity.isFinishing || activity.isDestroyed) return
        this.ready = ready
        params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).setActions(actions(playing, controls)).apply {
            sourceRect()?.let { setSourceRectHint(it) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setAutoEnterEnabled(ready).setSeamlessResizeEnabled(true)
        }.build()
        attempt { activity.setPictureInPictureParams(params) }
    }

    /** The middle of the window in the small window's shape, for the system to shrink from without stretching. */
    private fun sourceRect(): Rect? {
        val (width, height) = activity.window.decorView.run { width to height }
        if (width <= 0 || height <= 0) return null
        val across = minOf(width, height * 16 / 9)
        val down = minOf(height, width * 9 / 16)
        val left = (width - across) / 2
        val top = (height - down) / 2
        return Rect(left, top, left + across, top + down)
    }

    private fun attempt(change: () -> Unit) = try {
        change()
    } catch (error: IllegalStateException) {
        Log.w("PictureInPicture", "Rejected during an activity transition", error)
        Unit
    }

    private fun actions(playing: Boolean, controls: PlaybackControls): List<RemoteAction> {
        fun action(number: Int, icon: Int, label: Int, enabled: Boolean): RemoteAction {
            val intent = Intent(ACTION_COMMAND).setPackage(activity.packageName).putExtra(EXTRA_COMMAND, number)
            val pending = PendingIntent.getBroadcast(activity, number, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val text = activity.getString(label)
            return RemoteAction(Icon.createWithResource(activity, icon), text, text, pending).apply { isEnabled = enabled }
        }
        return listOf(
            action(0, R.drawable.ic_skip_previous, R.string.control_previous, controls.previous),
            if (playing) action(1, R.drawable.ic_pause, R.string.control_pause, controls.playPause) else action(2, R.drawable.ic_play, R.string.control_play, controls.playPause),
            action(3, R.drawable.ic_skip_next, R.string.control_next, controls.next),
        )
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            session.send(
                when (intent.getIntExtra(EXTRA_COMMAND, -1)) {
                    0 -> PlaybackCommand.Previous
                    1 -> PlaybackCommand.Pause
                    2 -> PlaybackCommand.Play
                    3 -> PlaybackCommand.Next
                    else -> return
                },
            )
        }
    }

    internal fun listen() = ContextCompat.registerReceiver(activity, receiver, IntentFilter(ACTION_COMMAND), ContextCompat.RECEIVER_NOT_EXPORTED)
    internal fun stopListening() = activity.unregisterReceiver(receiver)
}

/** While Now Playing is open: keeps [pip] ready for the user to leave a song with timed lyrics. */
@Composable
internal fun PictureInPictureEffect(pip: PictureInPicture) {
    val state by pip.session.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val repository = LocalSettingsRepository.current
    val wanted by remember(repository) { repository.get(SettingsKeys.PIP) }.collectAsStateWithLifecycle(false)
    val overlay by remember(repository) { repository.get(SettingsKeys.OVERLAY) }.collectAsStateWithLifecycle(false)
    val playing = state as? NowPlayingUiState.Playing
    // Between two songs it stays as it was.
    var timed by remember { mutableStateOf(false) }
    LaunchedEffect(playing?.lyrics) { if (playing?.lyrics != LyricsUiState.Loading) timed = playing?.lyrics is LyricsUiState.Timed }
    val running = (playing?.nowPlaying?.speed ?: 0f) > 0f
    val controls = playing?.nowPlaying?.controls ?: PlaybackControls()
    val window = LocalWindowInfo.current.containerSize
    LaunchedEffect(pip, wanted, overlay, timed, running, controls, window) {
        // With the overlay on there would be two.
        pip.update(wanted && timed && running && !(overlay && Settings.canDrawOverlays(context)), running, controls)
    }
    DisposableEffect(pip) {
        pip.listen()
        onDispose {
            pip.stopListening()
            pip.update(ready = false, playing = false, PlaybackControls())
        }
    }
}

/** What the small window shows. */
@Composable
internal fun PipLyrics(session: NowPlayingSession) {
    val state by session.uiState.collectAsStateWithLifecycle()
    val repository = LocalSettingsRepository.current
    val particles by remember(repository) { repository.get(SettingsKeys.PARTICLES) }.collectAsStateWithLifecycle(true)
    val playing = state as? NowPlayingUiState.Playing
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        if (playing == null) return@BoxWithConstraints
        val cover = rememberCover(playing.nowPlaying)
        val album = animatedAlbum(cover?.album ?: DefaultAlbumColors)
        ArtworkBackdrop(cover?.image, album)
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Box(Modifier.fillMaxSize().padding(horizontal = maxWidth * 0.07f, vertical = maxHeight * 0.1f)) {
                MiniLyrics(playing, particles, nextLine = true, album.primary, Modifier.fillMaxSize())
            }
        }
    }
}
