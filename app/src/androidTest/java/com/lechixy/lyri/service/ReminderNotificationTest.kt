package com.lechixy.lyri.service

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.PassengerActivity
import com.lechixy.lyri.R
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.reminder.Reminder
import com.lechixy.lyri.data.reminder.ReminderHistory
import com.lechixy.lyri.data.translate.LanguageDownload
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The real notifications, and what their buttons and a swipe leave behind. */
@RunWith(AndroidJUnit4::class)
class ReminderNotificationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifications = LyriNotifications(context)
    private val memory = StoredReminderMemory(context)
    private lateinit var before: ReminderHistory

    @Before fun allow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        before = memory.read()
        memory.update { ReminderHistory(shownAt = System.currentTimeMillis()) }
    }

    @After fun clear() {
        manager.cancelAll()
        memory.update { before }
    }

    private fun waitFor(what: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 5_000
        while (!what() && SystemClock.elapsedRealtime() < end) Thread.sleep(50)
        assertTrue(what())
    }

    private fun posted(channel: String): StatusBarNotification? = manager.activeNotifications.firstOrNull { it.notification.channelId == channel }

    private fun offer(): Notification {
        val cover = Bitmap.createBitmap(1_500, 1_500, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        val song = NowPlaying(PlaybackOrigin.MediaSession("music"), "Mavi", "Başka Biri", null, 200_000, 0, SystemClock.elapsedRealtime(), 1f, null, cover)
        notifications.show(Reminder(song, "Sana bir şarkı yazdım", favorite = false))
        waitFor { posted("song_reminder") != null }
        return posted("song_reminder")!!.notification
    }

    private fun Notification.press(label: Int) = actions.first { it.title == context.getString(label) }.actionIntent.send()

    @Test fun anOfferIsQuietAndCarriesTheSong() {
        val offer = offer()
        assertEquals(context.getString(R.string.reminder_title, "Mavi"), offer.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("♪ Sana bir şarkı yazdım", offer.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertNotNull(offer.getLargeIcon())
        assertTrue(offer.timeoutAfter > 0)
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel("song_reminder").importance)
    }

    @Test fun notTodayLastsUntilMidnight() {
        offer().press(R.string.reminder_mute)
        waitFor { memory.read().mutedUntil > System.currentTimeMillis() }
        assertTrue(memory.read().mutedUntil <= System.currentTimeMillis() + 25 * 3_600_000L)
        waitFor { posted("song_reminder") == null }
    }

    @Test fun aSwipeIsCounted() {
        offer().deleteIntent.send()
        waitFor { memory.read().swipes == 1 }
        // The system reports the end of its own time in the same way, which is no swipe.
        memory.update { it.copy(shownAt = 0) }
        offer().deleteIntent.send()
        Thread.sleep(500)
        assertEquals(1, memory.read().swipes)
    }

    @Test fun thePassengersOfferOpensTheLargeLyrics() {
        notifications.showPassenger()
        waitFor { posted("passenger") != null }
        val offer = posted("passenger")!!.notification
        assertEquals(context.getString(R.string.passenger_offer), offer.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel("passenger").importance)
        val opened = instrumentation.addMonitor(PassengerActivity::class.java.name, null, false)
        context.startActivity(PassengerActivity.intent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val activity = opened.waitForActivityWithTimeout(10_000)
        assertNotNull(activity)
        waitFor { activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        instrumentation.runOnMainSync { activity.finish() }
        notifications.hidePassenger()
        waitFor { posted("passenger") == null }
    }

    @Test fun aDownloadIsShownUntilItIsDone() {
        notifications.show(LanguageDownload(setOf("ja"), waiting = false))
        waitFor { posted("downloads") != null }
        assertTrue(posted("downloads")!!.notification.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
        notifications.show(LanguageDownload(setOf("ja", "ko"), waiting = true, mobile = true))
        waitFor { posted("downloads")?.notification?.actions?.size == 1 }
        notifications.show(null)
        waitFor { posted("downloads") == null }
    }
}
