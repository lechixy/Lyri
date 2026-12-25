package com.lechixy.lyri.screens.library

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.R
import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.Emphasis
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.LyricWord
import com.lechixy.lyri.data.lyrics.VocalLayer
import com.lechixy.lyri.screens.nowplaying.DefaultAlbumColors
import com.lechixy.lyri.screens.nowplaying.LoneLyricLine
import com.lechixy.lyri.screens.nowplaying.Night
import com.lechixy.lyri.screens.nowplaying.fittingType
import com.lechixy.lyri.screens.nowplaying.lyricTextStyle
import com.lechixy.lyri.screens.nowplaying.mixOklab
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed
import com.lechixy.lyri.screens.nowplaying.palette
import com.lechixy.lyri.screens.nowplaying.rememberFrameClock
import com.lechixy.lyri.screens.nowplaying.sung.SungLayout
import com.lechixy.lyri.screens.nowplaying.sung.SungModel

/** The lyrics are made for dark backdrops, so previews have one in the light theme too. */
private val Stage = mixOklab(Night, DefaultAlbumColors.secondary, 0.08f)

internal fun ThemeStyle.brush(): Brush = palette()?.let { Brush.horizontalGradient(listOf(it.start, it.middle, it.end)) } ?: Brush.horizontalGradient(listOf(Color.White, Color.White))

/** [text] in a theme's colours, at rest. */
@Composable
internal fun ThemeSample(text: String, style: ThemeStyle, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(Stage).padding(horizontal = 8.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Text(text, style = lyricTextStyle(16.sp, 720).copy(brush = remember(style) { style.brush() }), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private const val WORD_STARTS_MS = 700L
private const val WORD_ENDS_MS = 2_100L
/** Longer than any effect, so each has played out before the word is sung again. */
internal const val ROUND_MS = 4_200L

/** A line with nothing but [text], sung as the words of [theme]. */
internal fun previewRow(text: String, theme: String, particles: Boolean): LyricRow.Line {
    val parts = Regex("\\S+\\s*").findAll(text).map { it.value }.toList()
    val length = parts.sumOf { it.length }.coerceAtLeast(1)
    var at = 0
    fun time(offset: Int) = WORD_STARTS_MS + (WORD_ENDS_MS - WORD_STARTS_MS) * offset / length
    val words = parts.map { part -> LyricWord(part, time(at), time(at + part.length)).also { at += part.length } }
    val line = LyricLine(parts.joinToString(""), 0, WORD_ENDS_MS, words)
    at = 0
    val effects = parts.map { part -> (at until at + part.trimEnd().length).also { at += part.length } }
    val cue = Cue(0, line.text.length, theme, WORD_STARTS_MS, WORD_ENDS_MS, automatic = true, particles = particles)
    return LyricRow.Line(line, WORD_ENDS_MS, VocalLayer(line, listOf(cue), effects))
}

/** [text] sung over and over with a theme's effects, from the start of the line or [centered]. */
@Composable
internal fun ThemePreview(text: String, theme: String, style: ThemeStyle, particles: Boolean, modifier: Modifier = Modifier, height: Dp = 168.dp, background: Color = Stage, centered: Boolean = false, largest: TextUnit = 38.sp) {
    // The rest of the height is for what bursts out of the words.
    val room = if (centered) height - 40.dp else 80.dp
    val motion = rememberMotionAllowed(particles = true)
    val clock = rememberFrameClock()
    // Another motion starts from the beginning, so it is seen whole at once.
    val started = remember(theme, style.motion, style.letters) { SystemClock.elapsedRealtime() }
    val row = remember(text, theme, particles) { previewRow(text, theme, particles) }
    val styles = remember(theme, style) { mapOf(theme to style) }
    // Without animations the word rests in its colours, halfway through being sung.
    val position = remember(started, motion) { { if (motion) (clock() - started) % ROUND_MS else (WORD_STARTS_MS + WORD_ENDS_MS) / 2 } }
    BoxWithConstraints(modifier.height(height).clip(RoundedCornerShape(16.dp)).background(background).padding(horizontal = 40.dp, vertical = (height - room) / 2).clearAndSetSemantics { }) {
        val density = LocalDensity.current
        val type = with(density) { remember(row, maxWidth, density) { fittingType(row, maxWidth.toPx(), room.toPx()).let { it.copy(sizePx = minOf(it.sizePx, largest.toPx())) } } }
        // Lyrics start at the edge of their line, so a line as wide as its words is what can be centred.
        val width = if (centered) remember(row, type) { SungLayout(SungModel(row.lead!!.line), type, 0f, wrap = false).textWidth } else 0f
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            LoneLyricLine(row, true, null, position, styles, type, DefaultAlbumColors.primary, motion, particles, if (centered) Modifier.align(Alignment.Center).width(with(density) { width.toDp() + 2.dp }) else Modifier.align(Alignment.CenterStart).fillMaxWidth())
        }
    }
}

/** [text] with the words found in it, and their themes below. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TriedLine(text: String, themes: List<LibraryTheme>, viewModel: LibraryViewModel, onOpen: (String) -> Unit, modifier: Modifier) {
    // The text goes with its words: those of a longer text would lie outside a shorter one.
    var found by remember { mutableStateOf("" to emptyList<Emphasis>()) }
    LaunchedEffect(text) { viewModel.changes.collect { found = text to viewModel.find(text).highlights } }
    val (shown, words) = found
    val byId = remember(themes) { themes.associateBy { it.id } }
    Column(modifier, Arrangement.spacedBy(12.dp)) {
        val line = buildAnnotatedString {
            append(shown)
            words.forEach { word -> byId[word.theme]?.let { addStyle(SpanStyle(brush = it.style.brush()), word.start, word.end) } }
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 120.dp).clip(RoundedCornerShape(16.dp)).background(Stage).padding(20.dp), contentAlignment = Alignment.CenterStart) {
            Text(line, style = lyricTextStyle(28.sp), color = Color.White)
        }
        if (words.isEmpty() && shown.isNotBlank()) Text(stringResource(R.string.library_try_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            words.forEach { word ->
                val theme = byId[word.theme] ?: return@forEach
                AssistChip({ onOpen(theme.id) }, { Text("${shown.substring(word.start, word.end)} · ${theme.name}") })
            }
        }
    }
}
