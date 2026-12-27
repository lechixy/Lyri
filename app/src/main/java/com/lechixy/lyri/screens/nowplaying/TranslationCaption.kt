package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.data.lyrics.LyricRow

/** How long a line's meaning stays after it when nothing else is sung. */
private const val CAPTION_STAYS_MS = 1_200L

/** What both voices of the line mean, one under the other; null where there is nothing to say. */
internal fun LyricRow.Line.meaning(translated: Map<String, String>): String? =
    if (translated.isEmpty()) null else listOfNotNull(lead?.line?.text, backing?.line?.text).mapNotNull(translated::get).joinToString("\n").ifEmpty { null }

/** The meaning of the line sung at [positionMs]; of lines sung together, of the one that began last. */
internal fun captionAt(lines: List<LyricRow.Line>, translated: Map<String, String>, positionMs: Long): String? =
    lines.lastOrNull { it.startMs <= positionMs }?.takeIf { positionMs < it.endMs + CAPTION_STAYS_MS }?.meaning(translated)

/** What the line being sung means, as a subtitle under the tunnel, whose words have no place for it. */
@Composable
internal fun TranslationCaption(rows: List<LyricRow>, translated: Map<String, String>, positionProvider: () -> Long, motion: Boolean, modifier: Modifier = Modifier) {
    if (translated.isEmpty()) return
    val lines = remember(rows) { rows.filterIsInstance<LyricRow.Line>() }
    val position by rememberUpdatedState(positionProvider)
    val caption by remember(lines, translated) { derivedStateOf { captionAt(lines, translated, position()) } }
    val scale = LocalLyricScale.current
    AnimatedContent(
        caption, modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter, label = "caption",
        transitionSpec = {
            val enter = fadeIn(tween(240, 60)) + slideInVertically(tween(if (motion) 320 else 0)) { if (motion) it / 4 else 0 }
            (enter togetherWith fadeOut(tween(160))).using(SizeTransform(clip = false) { _, _ -> tween(0) })
        },
    ) { text ->
        Box(Modifier.fillMaxWidth(), Alignment.BottomCenter) {
            if (text != null) Text(
                text, Modifier.widthIn(max = 640.dp).padding(start = 24.dp, end = 24.dp, bottom = 14.dp), Color.White.copy(alpha = 0.92f), textAlign = TextAlign.Center,
                // Words fly by behind it.
                style = lyricTextStyle((17 * scale).sp, 600).copy(letterSpacing = 0.em, lineHeight = 1.3.em, shadow = Shadow(Color.Black.copy(alpha = 0.85f), blurRadius = 14f)),
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
