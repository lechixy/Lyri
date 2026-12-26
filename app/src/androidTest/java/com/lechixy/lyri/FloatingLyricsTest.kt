package com.lechixy.lyri

import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationManagerCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.screens.nowplaying.LyricsUiState
import com.lechixy.lyri.screens.nowplaying.NowPlayingUiState
import com.lechixy.lyri.testing.shoot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Leaves the real app while a song plays. Skipped where the app has no notification access, which only the user may
 * give, and where the song's lyrics can't be fetched.
 */
@RunWith(AndroidJUnit4::class)
class FloatingLyricsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val player = MediaSession(context, "test")
    private lateinit var activity: MainActivity

    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    private fun until(what: String, seconds: Int = 10, condition: () -> Boolean) {
        repeat(seconds * 5) {
            if (condition()) return
            Thread.sleep(200)
        }
        shoot("floating-timeout")
        throw AssertionError("Timed out: $what")
    }

    private fun play(playing: Boolean) = player.setPlaybackState(
        PlaybackState.Builder().setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, 60_000, if (playing) 1f else 0f)
            .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT).build(),
    )

    /** What the app on this device had, which the test gives back. */
    private var pip: Boolean? = null

    private fun overlayShown() = "Lyri lyrics}" in shell("dumpsys window windows")
    private fun set(overlay: Boolean) = runBlocking { activity.settingsRepository.set(SettingsKeys.OVERLAY, overlay) }
    private fun open() = context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    @After fun stop() {
        player.release()
        if (::activity.isInitialized) {
            set(overlay = false)
            pip?.let { runBlocking { activity.settingsRepository.set(SettingsKeys.PIP, it) } }
            instrumentation.runOnMainSync { activity.finish() }
        }
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW default")
    }

    @Test fun lyricsStayWhenTheAppIsLeft() {
        assumeTrue(context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context))
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        player.setMetadata(
            MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Blinding Lights").putString(MediaMetadata.METADATA_KEY_ARTIST, "The Weeknd")
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "After Hours").putLong(MediaMetadata.METADATA_KEY_DURATION, 200_000).build(),
        )
        play(true)
        player.isActive = true
        // Not startActivitySync: it waits for the main thread to rest, and the page never stops moving.
        open()
        until("app") {
            instrumentation.runOnMainSync {
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().firstOrNull()?.let { activity = it }
            }
            ::activity.isInitialized
        }
        runBlocking {
            pip = activity.settingsRepository.get(SettingsKeys.PIP).first()
            activity.settingsRepository.set(SettingsKeys.PIP, true)
        }
        val timed = try {
            until("lyrics", 25) { (activity.session.uiState.value as? NowPlayingUiState.Playing)?.lyrics is LyricsUiState.Timed }
            true
        } catch (_: AssertionError) {
            false
        }
        assumeTrue("No lyrics", timed)
        // The page tells the system about the small window a frame or two later, which takes seconds on a slow emulator.
        Thread.sleep(4_000)

        shell("input keyevent KEYCODE_HOME")
        until("small window") { activity.isInPictureInPictureMode }
        Thread.sleep(2_000)
        shoot("floating-pip")
        open()
        until("back in the app") { !activity.isInPictureInPictureMode }
        Thread.sleep(1_000)
        shoot("floating-back")

        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        set(overlay = true)
        Thread.sleep(4_000)
        assertFalse("Over its own lyrics", overlayShown())
        shell("input keyevent KEYCODE_HOME")
        until("overlay") { overlayShown() }
        Thread.sleep(1_500)
        assertFalse("Two windows", activity.isInPictureInPictureMode)
        shoot("floating-overlay")
        play(false)
        // The lyrics go on with another player if one is playing on the device.
        if ("state=PLAYING" !in shell("dumpsys media_session")) until("overlay gone while paused") { !overlayShown() }
        play(true)
        until("overlay back") { overlayShown() }
        set(overlay = false)
        until("overlay off") { !overlayShown() && "LyricsOverlayService" !in shell("dumpsys activity services ${context.packageName}") }
        assertTrue(runBlocking { activity.settingsRepository.get(SettingsKeys.PIP).first() })
    }
}
