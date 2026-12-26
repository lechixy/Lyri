package com.lechixy.lyri.screens.welcome

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.theme.LyriTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The tour with made-up permissions; it never touches the device's own. */
@RunWith(AndroidJUnit4::class)
class WelcomeTourTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val styles = LyricEmphasis(ThemeCatalog.parseOrNull(context.assets.open("lyric-themes.json").bufferedReader().readText())!!)
        .let { emphasis -> SampleThemes.associateWith { emphasis.style(it)!! } }
    private var state by mutableStateOf(WelcomeState(styles = styles, mayRestrict = true))
    private var asks = 0
    private var ends = 0
    private var restores = 0
    private var picks = 0

    private fun text(id: Int, vararg values: Any) = context.getString(id, *values)

    private fun show(width: Int = 400, height: Int = 860) {
        compose.mainClock.autoAdvance = false
        val actions = WelcomeActions(
            onAccess = { asks++ }, onTunnel = { state = state.copy(tunnel = it) }, onFloating = { state = state.copy(floating = it) }, onDone = { ends++ },
            onRestore = { restores++ }, onPickBackup = { picks++ },
        )
        compose.setContent {
            val metrics = context.resources.displayMetrics
            val density = minOf(metrics.widthPixels / width.toFloat(), metrics.heightPixels / height.toFloat())
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                LyriTheme(darkTheme = false) { Box(Modifier.requiredSize(width.dp, height.dp).testTag("page")) { WelcomeTour(state, actions) } }
            }
        }
        run(1_200)
    }

    private fun run(ms: Int) = repeat(ms / 16) { compose.mainClock.advanceTimeByFrame() }

    /** The clock stands still between frames, so `performScrollTo` would wait for ever; a finger does the scrolling. */
    private fun reveal(label: String): SemanticsNodeInteraction {
        val node = compose.onNodeWithText(label)
        repeat(12) { turn ->
            val at = node.fetchSemanticsNode()
            if (at.boundsInRoot.height >= at.size.height * 0.9f) return node
            compose.onNodeWithTag("page").performTouchInput {
                val x = width * 0.75f
                val (from, to) = if (turn < 6) 0.6f to 0.4f else 0.4f to 0.6f
                swipe(Offset(x, height * from), Offset(x, height * to), 200)
            }
            run(500)
        }
        return node
    }

    private fun tap(id: Int) {
        reveal(text(id)).performClick()
        run(1_300)
    }

    private fun see(id: Int, vararg values: Any) = reveal(text(id, *values)).assertIsDisplayed()

    private fun capture(name: String) {
        val image = compose.onNodeWithTag("page").captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir(null), "welcome-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun walk(name: String) {
        // The words of the first page are sung in real time.
        Thread.sleep(2_100)
        run(32)
        see(R.string.welcome_title)
        capture("$name-hello")
        tap(R.string.welcome_begin)
        see(R.string.welcome_access_not)
        capture("$name-access")
        compose.onNodeWithText(text(R.string.welcome_access_waiting)).assertDoesNotExist()
        tap(R.string.welcome_access_action)
        assertEquals(1, asks)
        tap(R.string.welcome_access_grey)
        see(R.string.welcome_access_app_info)
        capture("$name-waiting")

        // Access given outside shows at once, and asks for nothing more.
        state = state.copy(hasAccess = true)
        run(1_300)
        see(R.string.welcome_access_done)
        see(R.string.welcome_access_silent)
        compose.onNodeWithText(text(R.string.welcome_access_action)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.welcome_later)).assertDoesNotExist()
        state = state.copy(song = NowPlaying(PlaybackOrigin.MediaSession("music"), "Gece", "Melike", null, 1, 0, SystemClock.elapsedRealtime(), 1f, null))
        run(400)
        see(R.string.welcome_access_hears, "Gece · Melike")
        capture("$name-granted")

        tap(R.string.welcome_next)
        see(R.string.welcome_backup_body)
        compose.onNodeWithText(text(R.string.settings_backup_restore)).assertDoesNotExist()
        tap(R.string.settings_backup_choose_file)
        assertEquals(1, picks)
        state = state.copy(backupFound = true)
        run(1_300)
        see(R.string.welcome_backup_found_body)
        capture("$name-backup")
        tap(R.string.settings_backup_restore)
        assertEquals(1, restores)
        tap(R.string.welcome_next)
        capture("$name-look")
        tap(R.string.welcome_look_tunnel)
        compose.onNodeWithText(text(R.string.welcome_look_tunnel)).assertIsSelected()
        capture("$name-tunnel")
        tap(R.string.welcome_next)
        see(R.string.welcome_floating_ask)
        capture("$name-floating")
        tap(R.string.welcome_floating_switch)
        compose.onNodeWithText(text(R.string.welcome_floating_switch)).assertIsOn()
        capture("$name-floating-on")
        tap(R.string.welcome_next)
        see(R.string.welcome_done_title)
        see(R.string.welcome_sum_access_on)
        see(R.string.welcome_sum_floating_on)
        capture("$name-ready")
        assertEquals(0, ends)
        tap(R.string.welcome_start)
        assertEquals(1, ends)
    }

    @Test fun aPhoneWalksThrough() = show().let { walk("phone") }

    @Test fun aTabletWalksThrough() = show(1400, 860).let { walk("tablet") }

    @Test fun aLowWindowWalksThrough() = show(780, 360).let { walk("low") }

    /** Everything can be put off, and what is missing leads back to its page. */
    @Test fun accessCanWait() {
        show()
        tap(R.string.welcome_begin)
        tap(R.string.welcome_later)
        see(R.string.welcome_backup_title)
        tap(R.string.welcome_next)
        see(R.string.welcome_look_title)
        assertEquals(0, asks)
        tap(R.string.welcome_next)
        tap(R.string.welcome_next)
        see(R.string.welcome_almost_title)
        capture("phone-almost")
        tap(R.string.welcome_sum_access_off)
        see(R.string.welcome_access_title)
        compose.onNodeWithContentDescription(text(R.string.settings_back)).performClick()
        run(1_300)
        see(R.string.welcome_title)
        tap(R.string.welcome_skip)
        assertEquals(1, ends)
    }

    private fun pull(share: Float, ms: Long) {
        compose.onNodeWithTag("page").performTouchInput {
            val from = if (share > 0) 0.85f else 0.15f
            swipe(Offset(width * from, height * 0.5f), Offset(width * (from - share), height * 0.5f), ms)
        }
        run(1_300)
    }

    /** A finger turns the pages both ways, lets go of one it barely moved, and never ends the tour. */
    @Test fun aFingerTurnsThePages() {
        show()
        pull(-0.6f, 300)
        see(R.string.welcome_title)
        pull(0.12f, 1_500)
        see(R.string.welcome_title)
        compose.onNodeWithText(text(R.string.welcome_access_title)).assertDoesNotExist()
        pull(0.6f, 300)
        see(R.string.welcome_access_title)
        compose.onNodeWithText(text(R.string.welcome_title)).assertDoesNotExist()
        assertEquals(0, asks)
        pull(-0.6f, 300)
        see(R.string.welcome_title)
        repeat(7) { pull(0.6f, 300) }
        see(R.string.welcome_almost_title)
        assertEquals(0, ends)
    }

    /** What was allowed before is known from the start. */
    @Test fun aRepeatedTourKnowsWhatIsDone() {
        state = state.copy(hasAccess = true, canFloat = true, again = true)
        show()
        compose.onNodeWithText(text(R.string.welcome_close)).assertIsDisplayed()
        tap(R.string.welcome_begin)
        see(R.string.welcome_access_done)
        tap(R.string.welcome_next)
        tap(R.string.welcome_next)
        tap(R.string.welcome_next)
        see(R.string.welcome_floating_ready)
        assertEquals(0, asks)
    }
}
