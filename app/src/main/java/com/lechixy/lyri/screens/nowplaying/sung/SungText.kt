package com.lechixy.lyri.screens.nowplaying.sung

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.constrainHeight
import com.lechixy.lyri.R
import com.lechixy.lyri.screens.nowplaying.EmphasisPalette
import com.lechixy.lyri.screens.nowplaying.motion.SymbolPainter

/**
 * One layer of lyrics as text that [frame] draws anew whenever something it reads changes. Taps on themed words go to
 * [onEffect] with the word's index in the model's effects; [onTap], when given, takes every tap instead, with -1 beside those words.
 * [onLongPress] is for the whole text.
 */
@Composable
fun SungText(
    model: SungModel,
    type: SungType,
    palettes: List<EmphasisPalette?>,
    symbols: SymbolPainter?,
    frame: () -> SungFrame,
    modifier: Modifier = Modifier,
    onTap: ((effect: Int) -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onEffect: (Int) -> Unit = {},
) {
    val holder = remember(model, type) { LayoutHolder(model, type) }
    val painter = remember(symbols) { SungPainter(symbols) }
    val tap by rememberUpdatedState(onEffect)
    val anywhere by rememberUpdatedState(onTap)
    val long by rememberUpdatedState(onLongPress)
    val holds = onLongPress != null
    val resources = LocalResources.current
    val actions = remember(model, resources) {
        model.effects.mapIndexed { index, effect ->
            CustomAccessibilityAction(resources.getString(R.string.lyrics_replay_effect, model.text.substring(effect.start, effect.end))) {
                tap(index)
                true
            }
        }
    }
    val touch = if (model.effects.isEmpty() && onTap == null && !holds) Modifier else Modifier.pointerInput(holder, holds) {
        detectTapGestures(onLongPress = if (holds) ({ long?.invoke() }) else null) { offset ->
            val effect = holder.layout?.effectAt(offset.x, offset.y) ?: -1
            anywhere?.invoke(effect) ?: if (effect >= 0) tap(effect) else Unit
        }
    }
    Layout(
        content = {},
        modifier = modifier
            .semantics {
                text = AnnotatedString(model.text)
                if (actions.isNotEmpty()) customActions = actions
            }
            .then(touch)
            .drawBehind { holder.layout?.let { layout -> painter.run { draw(layout, frame(), palettes) } } },
    ) { _, constraints ->
        val layout = holder.at(constraints.maxWidth)
        // Filling a taller minimum keeps short text at the top; a smaller size would be centred in it.
        layout(constraints.maxWidth, constraints.constrainHeight(layout.height.toInt() + 1)) {}
    }
}

/** The layout of a model at its last measured width. */
private class LayoutHolder(private val model: SungModel, private val type: SungType) {
    var layout: SungLayout? = null; private set

    fun at(width: Int): SungLayout = layout?.takeIf { it.width == width.toFloat() } ?: SungLayout(model, type, width.toFloat()).also { layout = it }
}
