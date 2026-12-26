package com.lechixy.lyri.screens.nowplaying

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.lechixy.lyri.data.lyrics.LyricsTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingLookTest {
    private fun contrast(a: Color, b: Color): Float {
        val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
        return (high + 0.05f) / (low + 0.05f)
    }

    /** Whatever the cover, the album's colours can be read, and black surfaces stay black. */
    @Test fun albumColoursAreReadable() {
        val albums = listOf(
            DefaultAlbumColors, AlbumColors(Color(0xFFFFB04D), Color(0xFF4DD0E1), Color(0xFFB3261E)),
            AlbumColors(Color(0xFFF2F2F2), Color(0xFF9A9A9A), Color(0xFF555555)), AlbumColors(Color(0xFFFFF176), Color(0xFF81C784), Color(0xFF7986CB)),
        )
        for (album in albums) for (base in listOf(darkColorScheme(surface = Color.Black), lightColorScheme())) {
            val scheme = albumScheme(base, album)
            assertEquals(base.surface, scheme.surface)
            for ((on, under) in listOf(
                scheme.primary to scheme.surface, scheme.onPrimary to scheme.primary, scheme.onSecondaryContainer to scheme.secondaryContainer,
                scheme.onSurfaceVariant to scheme.surface,
            )) assertTrue("$on on $under of $album", contrast(on, under) >= 4.5f)
        }
    }

    /** Word by word one word fills up after another; line by line a whole line lights before the next. */
    @Test fun signsAreSungAsTheLyricsAre() {
        val words = LyricsTiming.Word.strokes!!
        assertEquals(listOf(1f, 1f), words.take(2).map { it.sung(0.4f) })
        assertEquals(listOf(0f, 0f), words.drop(2).map { it.sung(0.4f) })
        assertTrue(words.first().sung(0.1f) in 0.3f..0.7f)
        assertTrue(LyricsTiming.Line.strokes!!.none { it.sweeps })
        for (timing in listOf(LyricsTiming.Word, LyricsTiming.Mixed, LyricsTiming.Line)) assertTrue(timing.strokes!!.all { it.sung(0.86f) == 1f })
        assertNull(LyricsTiming.Plain.strokes)
    }

    /** Sound sets out when the music goes on, and closes in when it pauses; no ring is there before or after. */
    @Test fun ringsGoTheWayOfTheMusic() {
        for (index in 0..2) {
            assertTrue(signRing(index, 0.7f, playing = true).reach > signRing(index, 0.4f, playing = true).reach)
            assertTrue(signRing(index, 0.7f, playing = false).reach < signRing(index, 0.4f, playing = false).reach)
            for (playing in listOf(true, false)) for (end in listOf(0f, 1f)) assertEquals(0f, signRing(index, end, playing).strength, 0.001f)
        }
    }

    /** The bubble stands under its button, above it where the window ends, and never past the window's edge; its tail finds the button. */
    @Test fun bubbleFindsRoom() {
        val bubble = IntSize(268, 200)
        val under = placeBubble(IntRect(40, 300, 88, 348), IntSize(1000, 800), bubble, 42, 2, 8)
        assertEquals(IntOffset(22, 350), under.corner)
        assertEquals(42, under.tail)
        assertEquals(false, under.above)
        val above = placeBubble(IntRect(40, 700, 88, 748), IntSize(1000, 800), bubble, 42, 2, 8)
        assertEquals(IntOffset(22, 498), above.corner)
        assertEquals(true, above.above)
        val right = placeBubble(IntRect(300, 300, 348, 348), IntSize(360, 800), bubble, 42, 2, 8)
        assertEquals(84, right.corner.x)
        assertEquals(240, right.tail)
    }

    /** Sound leaves the string one wave after the other, and nothing of it stays. */
    @Test fun wavesLeaveTheString() {
        assertTrue(soundWave(0, 0.2f).strength > 0f)
        assertEquals(0f, soundWave(1, 0.2f).strength, 0f)
        assertTrue(soundWave(0, 0.6f).radius > soundWave(1, 0.6f).radius)
        for (index in 0..1) for (end in listOf(0f, 1f)) assertEquals(0f, soundWave(index, end).strength, 0f)
    }

    private val green = 0xFF1ED760.toInt()
    private val black = 0xFF000000.toInt()

    /** A disc with a bar on it: the bar becomes a hole, and the empty room around it goes. */
    @Test fun appSignIsCutOut() {
        val picture = IntArray(40 * 40) { index ->
            val x = index % 40
            val y = index / 40
            if (x !in 10..29 || y !in 12..27) 0 else if (y in 18..20 && x in 14..25) black else green
        }
        val cut = cutSymbol(picture, 40, oneColour = false)!!
        assertEquals(20, cut.side)
        // As wide as the square, centred in its height.
        assertEquals(0, cut.pixels[1 * 20 + 10] ushr 24)
        assertEquals(255, cut.pixels[3 * 20 + 10] ushr 24)
        assertEquals(0, cut.pixels[9 * 20 + 10] ushr 24)
        assertNotNull(cutSymbol(picture, 40, oneColour = true))
    }

    @Test fun aPictureThatFillsItsLayerIsNoSign() {
        assertNull(cutSymbol(IntArray(400) { green }, 20, oneColour = false))
        assertNull(cutSymbol(IntArray(400), 20, oneColour = true))
    }
}
