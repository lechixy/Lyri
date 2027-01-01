package com.lechixy.lyri.service

import android.service.notification.NotificationListenerService
import com.lechixy.lyri.data.favorites.FavoriteLines
import com.lechixy.lyri.data.lyrics.LyricsSource
import com.lechixy.lyri.data.playback.PlaybackSource
import com.lechixy.lyri.data.playback.PlaybackSourceState
import com.lechixy.lyri.data.reminder.PassengerOffer
import com.lechixy.lyri.data.reminder.ReminderMode
import com.lechixy.lyri.data.reminder.SongReminder
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.data.settings.SettingsRepository
import com.lechixy.lyri.util.TimeSource
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Lyri reads no notifications. Enabling this listener is what lets the app read the
 * active media sessions of other apps through `MediaSessionManager`. The system keeps it
 * running, so the lyrics of a song can be offered while the app is closed.
 */
@AndroidEntryPoint
class LyriNotificationListener : NotificationListenerService() {
    @Inject lateinit var playback: PlaybackSource
    @Inject lateinit var lyrics: LyricsSource
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var favorites: FavoriteLines
    @Inject lateinit var onScreen: LyricsOnScreen
    @Inject lateinit var memory: StoredReminderMemory
    @Inject lateinit var notifications: LyriNotifications
    @Inject lateinit var time: TimeSource
    @Inject lateinit var car: CarLink

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var running: Job? = null

    override fun onListenerConnected() {
        playback.refreshPermission()
        running?.cancel()
        val mode = settings.get(SettingsKeys.SONG_REMINDER).map { name -> ReminderMode.entries.firstOrNull { it.name == name } ?: ReminderMode.Session }
        val drive = combine(car.connected, settings.get(SettingsKeys.PASSENGER)) { connected, wanted -> connected && wanted }.distinctUntilChanged()
        running = scope.launch {
            launch {
                val plays = playback.state.map { it is PlaybackSourceState.Active && it.nowPlaying.speed > 0f }
                PassengerOffer(drive, plays, onScreen.open, time, notifications::showPassenger, notifications::hidePassenger).run()
            }
            // On a drive the passenger has an offer of their own.
            val seen = combine(onScreen.reading, drive) { reading, driving -> reading || driving }
            // While it is off nothing is followed in the background.
            mode.map { it != ReminderMode.Off }.distinctUntilChanged().collectLatest { on ->
                if (on) SongReminder(playback.state, lyrics, mode, favorites.all, seen, memory, time, notifications::show, notifications::hideReminder).run()
                else notifications.hideReminder()
            }
        }
    }

    override fun onListenerDisconnected() {
        running?.cancel()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
