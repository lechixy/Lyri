package com.lechixy.lyri.screens.welcome

import kotlin.math.sign
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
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
    private var questions = 0

    private fun text(id: Int, vararg values: Any) = context.getString(id, *values)

    private fun show(width: Int = 400, height: Int = 860) {
        compose.mainClock.autoAdvance = false
        val actions = WelcomeActions(
            onAccess = { asks++ }, onLook = { state = state.copy(look = it) }, onFloating = { state = state.copy(floating = it) }, onDone = { ends++ },
            onRestore = { restores++ }, onPickBackup = { picks++ }, onNotify = { questions++ },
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
        repeat(20) {
            val at = node.fetchSemanticsNode()
            if (at.boundsInRoot.height >= at.size.height * 0.9f) return node
            val pages = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            val area = pages.fetchSemanticsNodes().first().boundsInRoot
            val far = at.positionInRoot.y + at.size.height / 2f - area.center.y
            pages[0].performTouchInput {
                // Slowly, or it would fly past; the first bit of the way only tells a drag from a tap.
                val by = far.coerceIn(-height * 0.3f, height * 0.3f) + viewConfiguration.touchSlop * sign(far)
                // Along the empty edge: over a switch, a drag the page has no room for would count as a tap.
                swipe(Offset(width * 0.01f, centerY + by / 2), Offset(width * 0.01f, centerY - by / 2), 900)
            }
            run(200)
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
        tap(R.string.welcome_backup_have)
        assertEquals(1, picks)
        compose.onNodeWithText(text(R.string.welcome_backup_restore)).assertDoesNotExist()
        state = state.copy(backupFound = true)
        run(1_300)
        tap(R.string.welcome_backup_restore)
        assertEquals(1, restores)
        capture("$name-backup")
        tap(R.string.welcome_begin)
        see(R.string.welcome_look_title)
        capture("$name-look")
        for ((label, look) in listOf(R.string.welcome_look_words to WelcomeLook.Words, R.string.welcome_look_lines to WelcomeLook.Lines)) {
            tap(label)
            compose.onNodeWithText(text(label)).assertIsSelected()
            assertEquals(look, state.look)
            capture("$name-look-${look.name}")
        }
        tap(R.string.welcome_next)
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
        see(R.string.welcome_notify_ask)
        see(R.string.welcome_floating_ask)
        capture("$name-elsewhere")
        tap(R.string.welcome_notify_switch)
        assertEquals(1, questions)
        state = state.copy(notifies = true)
        run(400)
        see(R.string.welcome_notify_on)
        tap(R.string.welcome_floating_switch)
        compose.onNodeWithText(text(R.string.welcome_floating_switch)).assertIsOn()
        capture("$name-elsewhere-on")
        tap(R.string.welcome_next)
        see(R.string.welcome_done_title)
        see(R.string.welcome_sum_access_on)
        see(R.string.welcome_sum_floating_on)
        see(R.string.welcome_sum_notify_on)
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
        see(R.string.welcome_look_title)
        tap(R.string.welcome_next)
        tap(R.string.welcome_later)
        see(R.string.welcome_elsewhere_title)
        assertEquals(0, asks)
        tap(R.string.welcome_next)
        assertEquals(0, questions)
        see(R.string.welcome_almost_title)
        see(R.string.welcome_sum_notify_off)
        capture("phone-almost")
        tap(R.string.welcome_sum_access_off)
        see(R.string.welcome_access_title)
        repeat(2) {
            compose.onNodeWithContentDescription(text(R.string.settings_back)).performClick()
            run(1_300)
        }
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
        compose.onNodeWithText(text(R.string.welcome_look_title)).assertDoesNotExist()
        pull(0.6f, 300)
        see(R.string.welcome_look_title)
        compose.onNodeWithText(text(R.string.welcome_title)).assertDoesNotExist()
        assertEquals(0, asks)
        pull(-0.6f, 300)
        see(R.string.welcome_title)
        repeat(6) { pull(0.6f, 300) }
        see(R.string.welcome_almost_title)
        assertEquals(0, ends)
    }

    /** What was allowed before is known from the start. */
    @Test fun aRepeatedTourKnowsWhatIsDone() {
        state = state.copy(hasAccess = true, canFloat = true, again = true)
        show()
        compose.onNodeWithText(text(R.string.welcome_close)).assertIsDisplayed()
        tap(R.string.welcome_begin)
        tap(R.string.welcome_next)
        see(R.string.welcome_access_done)
        tap(R.string.welcome_next)
        see(R.string.welcome_floating_ready)
        assertEquals(0, asks)
    }
}
