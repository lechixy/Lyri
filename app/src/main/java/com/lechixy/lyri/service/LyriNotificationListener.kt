package com.lechixy.lyri.service

import android.service.notification.NotificationListenerService
import com.lechixy.lyri.data.favorites.FavoriteLines
import com.lechixy.lyri.data.lyrics.LyricsSource
import com.lechixy.lyri.data.playback.PlaybackSource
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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var running: Job? = null

    override fun onListenerConnected() {
        playback.refreshPermission()
        running?.cancel()
        val mode = settings.get(SettingsKeys.SONG_REMINDER).map { name -> ReminderMode.entries.firstOrNull { it.name == name } ?: ReminderMode.Session }
        running = scope.launch {
            // While it is off nothing is followed in the background.
            mode.map { it != ReminderMode.Off }.distinctUntilChanged().collectLatest { on ->
                if (on) SongReminder(playback.state, lyrics, mode, favorites.all, onScreen.reading, memory, time, notifications::show, notifications::hideReminder).run()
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
