package com.lechixy.lyri.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.core.graphics.scale
import com.lechixy.lyri.MainActivity
import com.lechixy.lyri.PassengerActivity
import com.lechixy.lyri.R
import com.lechixy.lyri.data.reminder.REMINDER_STAYS_MS
import com.lechixy.lyri.data.reminder.Reminder
import com.lechixy.lyri.data.reminder.ReminderHistory
import com.lechixy.lyri.data.reminder.ReminderMemory
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.data.settings.SettingsRepository
import com.lechixy.lyri.data.translate.LanguageDownload
import com.lechixy.lyri.data.translate.TranslationSource
import com.lechixy.lyri.module.ApplicationScope
import com.lechixy.lyri.screens.nowplaying.LANGUAGE_MB
import com.lechixy.lyri.screens.nowplaying.languageNames
import com.lechixy.lyri.util.TimeSource
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val REMINDER_CHANNEL = "song_reminder"
private const val DOWNLOAD_CHANNEL = "downloads"
private const val PASSENGER_CHANNEL = "passenger"
/** 1 and 2 belong to the services for the floating lyrics and for a recording. */
private const val REMINDER_ID = 11
private const val DOWNLOAD_ID = 12
private const val PASSENGER_ID = 13
/** Side of the cover in a notification, in pixels. */
private const val COVER_PX = 256

/** Kept beside the settings and out of their backup, as it says nothing about another device. */
@Singleton
class StoredReminderMemory @Inject constructor(@ApplicationContext context: Context) : ReminderMemory {
    private val store by lazy { context.getSharedPreferences("song_reminder", Context.MODE_PRIVATE) }

    @Synchronized
    override fun read() = ReminderHistory(store.getLong("heard", 0), store.getLong("shown", 0), store.getInt("swipes", 0), store.getLong("muted", 0))

    @Synchronized
    override fun update(change: (ReminderHistory) -> ReminderHistory) {
        val next = change(read())
        store.edit { putLong("heard", next.heardAt).putLong("shown", next.shownAt).putInt("swipes", next.swipes).putLong("muted", next.mutedUntil) }
    }
}

/** The app's quiet notifications: the lyrics of a playing song, and languages on their way for the translation. */
@Singleton
class LyriNotifications @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun show(reminder: Reminder) {
        val song = reminder.song
        val line = context.getString(R.string.reminder_line, reminder.line)
        post(
            REMINDER_ID,
            builder(REMINDER_CHANNEL, R.string.reminder_channel)
                .setContentTitle(context.getString(if (reminder.favorite) R.string.reminder_favorite else R.string.reminder_title, song.title))
                .setContentText(line).setStyle(NotificationCompat.BigTextStyle().bigText(line))
                .setLargeIcon(song.artwork?.let(::cover))
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                .setAutoCancel(true)
                // Should the app be gone by then, the system takes it away.
                .setTimeoutAfter(REMINDER_STAYS_MS + 5_000)
                .setContentIntent(PendingIntent.getActivity(context, 1, MainActivity.lyrics(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setDeleteIntent(action(ReminderReceiver.SWIPED))
                .apply { if (Settings.canDrawOverlays(context)) addAction(R.drawable.ic_apps, context.getString(R.string.reminder_float), action(ReminderReceiver.FLOAT)) }
                .addAction(R.drawable.ic_close, context.getString(R.string.reminder_mute), action(ReminderReceiver.MUTE)),
        )
    }

    fun hideReminder() = manager.cancel(REMINDER_ID)

    /** Offers the large lyrics to the passenger. It names no song, as it stays while the songs change. */
    fun showPassenger() {
        val text = context.getString(R.string.passenger_offer_text)
        post(
            PASSENGER_ID,
            builder(PASSENGER_CHANNEL, R.string.passenger)
                .setContentTitle(context.getString(R.string.passenger_offer))
                .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 2, PassengerActivity.intent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)),
        )
    }

    fun hidePassenger() = manager.cancel(PASSENGER_ID)

    /** Null takes it away. */
    fun show(download: LanguageDownload?) {
        if (download == null) return manager.cancel(DOWNLOAD_ID)
        val names = languageNames(download.languages, context.resources.configuration.locales[0])
        val title = if (!download.waiting) R.string.translate_downloading else if (download.mobile) R.string.translate_waiting else R.string.translate_offline
        post(
            DOWNLOAD_ID,
            builder(DOWNLOAD_CHANNEL, R.string.download_channel)
                .setContentTitle(context.getString(title, names))
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setContentIntent(PendingIntent.getActivity(context, 1, MainActivity.lyrics(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .apply {
                    if (!download.waiting) setProgress(0, 0, true)
                    else if (download.mobile) addAction(R.drawable.ic_download, context.getString(R.string.translate_over_mobile, LANGUAGE_MB * download.languages.size), action(ReminderReceiver.OVER_MOBILE))
                },
        )
    }

    private fun builder(channel: String, name: Int): NotificationCompat.Builder {
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(channel, context.getString(name), NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_nav_lyrics).setSilent(true).setShowWhen(false).setOnlyAlertOnce(true)
    }

    private fun post(id: Int, notification: NotificationCompat.Builder) {
        if (!manager.areNotificationsEnabled()) return
        try {
            manager.notify(id, notification.build())
        } catch (_: SecurityException) {
            // The user took the permission back just now.
        }
    }

    private fun action(name: String) =
        PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)

    /** A player's cover may be larger than a notification may carry. */
    private fun cover(art: Bitmap): Bitmap? = try {
        val soft = if (art.config == Bitmap.Config.HARDWARE) art.copy(Bitmap.Config.ARGB_8888, false) else art
        val share = COVER_PX.toFloat() / maxOf(soft.width, soft.height)
        if (share >= 1) soft else soft.scale(maxOf(1, (soft.width * share).toInt()), maxOf(1, (soft.height * share).toInt()))
    } catch (_: RuntimeException) {
        null // recycled by the player meanwhile
    }
}

/** Says in a notification that languages are being downloaded while the app, which says so itself, is not open. */
@Singleton
class DownloadNotifier @Inject constructor(
    private val translation: TranslationSource,
    private val onScreen: LyricsOnScreen,
    private val notifications: LyriNotifications,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            combine(translation.downloading, onScreen.app) { download, open -> download.takeIf { !open } }.distinctUntilChanged().collect(notifications::show)
        }
    }
}

/** What the user does with the notifications, other than opening the app. */
@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {
    @Inject lateinit var memory: StoredReminderMemory
    @Inject lateinit var notifications: LyriNotifications
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var translation: TranslationSource
    @Inject lateinit var time: TimeSource
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val now = time.currentTimeMillis()
        when (intent.action) {
            // The system tells of its own timeout in the same way.
            SWIPED -> memory.update { if (now - it.shownAt < REMINDER_STAYS_MS) it.copy(swipes = it.swipes + 1) else it }
            MUTE -> {
                val zone = ZoneId.systemDefault()
                memory.update { it.copy(mutedUntil = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()) }
                notifications.hideReminder()
            }
            FLOAT -> {
                notifications.hideReminder()
                memory.update { it.copy(swipes = 0) }
                val pending = goAsync()
                scope.launch {
                    try {
                        settings.set(SettingsKeys.OVERLAY, true)
                        LyricsOverlayService.start(context)
                    } finally {
                        pending.finish()
                    }
                }
            }
            OVER_MOBILE -> translation.downloadOverMobile()
        }
    }

    companion object {
        const val SWIPED = "swiped"
        const val MUTE = "mute"
        const val FLOAT = "float"
        const val OVER_MOBILE = "over_mobile"
    }
}
