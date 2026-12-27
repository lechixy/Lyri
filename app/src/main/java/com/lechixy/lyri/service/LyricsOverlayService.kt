package com.lechixy.lyri.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lechixy.lyri.MainActivity
import com.lechixy.lyri.R
import com.lechixy.lyri.data.settings.OverlaySize
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.data.settings.SettingsRepository
import com.lechixy.lyri.screens.nowplaying.NowPlayingSession
import com.lechixy.lyri.screens.nowplaying.NowPlayingUiState
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Players stop for a moment between two songs. */
private const val HIDE_AFTER_MS = 1_500L
private const val CLOSE_AFTER_MS = 5 * 60_000L

/** How the floating lyrics look. */
data class OverlayLook(val widthDp: Int, val opacity: Float, val nextLine: Boolean, val locked: Boolean, val particles: Boolean, val textScale: Float = 1f)

/** Shows the lyrics over other apps while a song plays and the app does not show them itself. */
@AndroidEntryPoint
class LyricsOverlayService : Service() {
    @Inject lateinit var session: NowPlayingSession
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var onScreen: LyricsOnScreen

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var window: OverlayWindow? = null
    private val screenOn = MutableStateFlow(true)
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn.value = intent.action == Intent.ACTION_SCREEN_ON
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        try {
            ServiceCompat.startForeground(
                this, 1, notification(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        } catch (error: IllegalStateException) {
            // Started just as the app went away; it starts again when the app opens.
            Log.w(TAG, "Not allowed to start", error)
            stopSelf()
            return
        }
        onScreen.floating.value = true
        screenOn.value = getSystemService(PowerManager::class.java).isInteractive
        ContextCompat.registerReceiver(
            this, screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }, ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        val window = OverlayWindow(this, session, settings, scope, ::turnOff).also { window = it }
        scope.launch { settings.get(SettingsKeys.OVERLAY).collect { if (!it) stopSelf() } }
        scope.launch { look().collect { window.update(it) } }
        val playing = session.uiState.map { it is NowPlayingUiState.Playing && it.nowPlaying.speed > 0f }.distinctUntilChanged()
        scope.launch {
            combine(playing, onScreen.any, screenOn) { plays, seen, on -> Triple(plays, seen, on) }.collectLatest { (plays, seen, on) ->
                if (seen || !on) window.hide()
                else if (plays) {
                    if (!window.show()) stopSelf()
                } else {
                    delay(HIDE_AFTER_MS)
                    window.hide()
                }
            }
        }
        scope.launch {
            playing.collectLatest {
                if (it) return@collectLatest
                delay(CLOSE_AFTER_MS)
                stopSelf()
            }
        }
    }

    private fun look() = combine(
        settings.get(SettingsKeys.OVERLAY_SIZE), settings.get(SettingsKeys.OVERLAY_OPACITY), settings.get(SettingsKeys.OVERLAY_NEXT_LINE),
        settings.get(SettingsKeys.OVERLAY_LOCKED), settings.get(SettingsKeys.PARTICLES),
    ) { size, opacity, next, locked, particles ->
        OverlayLook((OverlaySize.entries.firstOrNull { it.name == size } ?: OverlaySize.Medium).widthDp, opacity.coerceIn(0, 100) / 100f, next, locked, particles)
    }.combine(settings.settings.map { it.textSize.scale }.distinctUntilChanged()) { look, scale -> look.copy(textScale = scale) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CLOSE) turnOff()
        return START_NOT_STICKY
    }

    private fun turnOff() {
        window?.hide()
        scope.launch { settings.set(SettingsKeys.OVERLAY, false) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        window?.onConfigurationChanged()
    }

    override fun onDestroy() {
        onScreen.floating.value = false
        window?.let {
            it.hide()
            unregisterReceiver(screen)
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun notification() = NotificationCompat.Builder(this, CHANNEL)
        .also {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.overlay_channel), NotificationManager.IMPORTANCE_LOW))
        }
        .setSmallIcon(R.drawable.ic_nav_lyrics)
        .setContentTitle(getString(R.string.overlay_notification))
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .addAction(
            R.drawable.ic_close, getString(R.string.action_close),
            PendingIntent.getService(this, 0, Intent(this, LyricsOverlayService::class.java).setAction(ACTION_CLOSE), PendingIntent.FLAG_IMMUTABLE),
        )
        .setOngoing(true).setSilent(true).setShowWhen(false)
        .build()

    companion object {
        private const val TAG = "LyricsOverlayService"
        private const val CHANNEL = "overlay"
        private const val ACTION_CLOSE = "close"

        /** Starts it when the system lets the app draw over others. Call while the app is open. */
        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, LyricsOverlayService::class.java))
            } catch (error: IllegalStateException) {
                Log.w(TAG, "Not allowed to start", error)
            }
        }
    }
}
