package com.lechixy.lyri.service

import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowManager.LayoutParams
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.data.effects.LyricEffects
import com.lechixy.lyri.data.emphasis.EmphasisSource
import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.layered
import com.lechixy.lyri.data.emphasis.plainEmphasis
import com.lechixy.lyri.data.lyrics.CreditsSource
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.Lyrics
import com.lechixy.lyri.data.lyrics.LyricsCandidate
import com.lechixy.lyri.data.lyrics.LyricsResult
import com.lechixy.lyri.data.lyrics.LyricsSearch
import com.lechixy.lyri.data.lyrics.LyricsSearchResult
import com.lechixy.lyri.data.lyrics.LyricsSource
import com.lechixy.lyri.data.lyrics.SongChoice
import com.lechixy.lyri.data.lyrics.SongChoices
import com.lechixy.lyri.data.lyrics.TrackInfo
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackCommand
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.playback.PlaybackSource
import com.lechixy.lyri.data.playback.PlaybackSourceState
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.data.settings.SettingsRepository
import com.lechixy.lyri.screens.nowplaying.NowPlayingSession
import com.lechixy.lyri.testing.shoot
import com.lechixy.lyri.util.SystemTimeSource
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The floating card on a real screen, with a made-up song. */
@RunWith(AndroidJUnit4::class)
class OverlayWindowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    // A name of its own for each test: the last one's store may still be closing.
    private val file = File(context.cacheDir, "overlay-test-${System.nanoTime()}.preferences_pb")
    private val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = CoroutineScope(scope.coroutineContext + Dispatchers.IO)) { file })
    private var closed = 0
    private lateinit var window: OverlayWindow

    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    @Before fun setUp() = runBlocking {
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("input keyevent KEYCODE_HOME")
        withContext(Dispatchers.Main) { window = OverlayWindow(context, session(), settings, scope) { closed++ } }
    }

    @After fun tearDown() {
        instrumentation.runOnMainSync { window.hide() }
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW default")
        scope.cancel()
        file.delete()
    }

    private fun session(): NowPlayingSession {
        val song = NowPlaying(PlaybackOrigin.MediaSession("pkg"), "Song", "Artist", null, 100_000, 1_000, SystemClock.elapsedRealtime(), 1f, null)
        val source = object : PlaybackSource {
            override val state = MutableStateFlow<PlaybackSourceState>(PlaybackSourceState.Active(song))
            override fun refreshPermission() = Unit
            override fun send(origin: PlaybackOrigin, command: PlaybackCommand) = Unit
        }
        val engine = LyricEmphasis(LyricEffects.load(context).catalog)
        val emphasis = object : EmphasisSource {
            override suspend fun row(row: LyricRow.Line) = engine.layered(row)
            override suspend fun plain(text: String) = engine.plainEmphasis(text)
            override suspend fun tunnel(lines: List<LyricLine>) = emptyList<com.lechixy.lyri.data.tunnel.TunnelUnit>()
            override suspend fun styles(themes: Set<String>) = themes.associateWith { engine.style(it)!! }
        }
        val lines = List(20) { LyricLine(if (it % 2 == 0) "I love you more than all the stars tonight" else "Bu gece kalbim yanıyor", it * 4_000L, it * 4_000L + 4_000) }
        return NowPlayingSession(
            source, object : LyricsSource { override suspend fun get(track: TrackInfo) = LyricsResult.Loaded(Lyrics.Timed(lines)) },
            SystemTimeSource(), emphasis, object : CreditsSource { override suspend fun writers(track: TrackInfo) = null },
            object : SongChoices {
                override suspend fun get(key: String) = SongChoice()
                override suspend fun put(key: String, choice: SongChoice) = Unit
            },
            object : LyricsSearch { override suspend fun search(text: String, track: TrackInfo) = LyricsSearchResult.Found(emptyList<LyricsCandidate>()) }, scope,
        )
    }

    private fun show() {
        assertTrue(runBlocking { withContext(Dispatchers.Main) { window.show() } })
        Thread.sleep(2_500)
    }

    /** Where the card is on the screen, from the window manager. */
    private fun card(): Rect {
        val dump = shell("dumpsys window windows")
        val part = dump.substringAfter("Lyri lyrics}:").substringBefore("Window #")
        val (l, t, r, b) = Regex("""\bframe=\[(\d+),(\d+)\]\[(\d+),(\d+)\]""").find(part)!!.destructured
        return Rect(l.toInt(), t.toInt(), r.toInt(), b.toInt())
    }

    private fun drag(from: Pair<Int, Int>, to: Pair<Int, Int>, held: () -> Unit = {}) {
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, y: Float) {
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            instrumentation.uiAutomation.injectInputEvent(event, true)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, from.first.toFloat(), from.second.toFloat())
        for (step in 1..12) {
            Thread.sleep(16)
            send(MotionEvent.ACTION_MOVE, from.first + (to.first - from.first) * step / 12f, from.second + (to.second - from.second) * step / 12f)
        }
        Thread.sleep(300)
        held()
        send(MotionEvent.ACTION_UP, to.first.toFloat(), to.second.toFloat())
        Thread.sleep(700)
    }

    @Test fun itGoesToTheSideItIsDraggedTo() {
        show()
        shoot("overlay")
        val before = card()
        val width = context.resources.displayMetrics.widthPixels
        assertTrue("$before", before.right > width * 0.9f)
        drag(before.centerX() to before.centerY(), width / 5 to before.centerY() + 600) { shoot("overlay-drag") }
        val after = card()
        assertTrue("$after", after.left < width * 0.1f)
        assertEquals((before.top + 600).toFloat(), after.top.toFloat(), 40f)
        assertEquals(false, runBlocking { settings.get(SettingsKeys.OVERLAY_RIGHT).first() })
        assertEquals(0, closed)
    }

    @Test fun theCrossClosesIt() {
        show()
        val card = card()
        val metrics = context.resources.displayMetrics
        val size = Regex("""(\d+)x(\d+)""").find(shell("wm size"))!!.destructured.toList().map { it.toInt() }
            // The system tells the size of an upright screen.
            .let { if (metrics.widthPixels > metrics.heightPixels) it.sortedDescending() else it.sorted() }
        drag(card.centerX() to card.centerY(), size[0] / 2 to size[1] - (32 + 32 + 24) * metrics.densityDpi / 160) { shoot("overlay-close") }
        assertEquals(1, closed)
    }

    @Test fun locksAndResizes() {
        show()
        val before = card()
        instrumentation.runOnMainSync { window.update(OverlayLook(240, 0f, nextLine = false, locked = true, particles = true)) }
        Thread.sleep(600)
        shoot("overlay-small")
        assertTrue(card().width() < before.width())
        val part = shell("dumpsys window windows").substringAfter("Lyri lyrics}:").substringBefore("Window #")
        // Some devices write the flags by name and some as a number.
        val untouchable = "NOT_TOUCHABLE" in part || Regex("""\bfl=([0-9a-f]+)""").find(part)?.let { it.groupValues[1].toLong(16) and LayoutParams.FLAG_NOT_TOUCHABLE.toLong() != 0L } == true
        assertTrue(part.take(1500), untouchable && "alpha=0.8" in part)
    }
}
