package com.lechixy.lyri.screens.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lechixy.lyri.R
import com.lechixy.lyri.components.settings.SettingSwitch
import com.lechixy.lyri.components.settings.SettingsExpander
import com.lechixy.lyri.data.lyrics.LyricsPreferences
import com.lechixy.lyri.data.lyrics.LyricsProviderId
import com.lechixy.lyri.screens.nowplaying.icon
import com.lechixy.lyri.data.romanize.WritingSystem
import com.lechixy.lyri.data.settings.LocalSettingsRepository
import com.lechixy.lyri.data.settings.SettingsKeys
import kotlinx.coroutines.launch

/** Where lyrics are looked for: which providers, and which of them counts more. */
@Composable
internal fun LyricsProvidersSetting(viewModel: SettingsViewModel) {
    val preferences by viewModel.lyricsPreferences.collectAsStateWithLifecycle()
    val usual = LyricsPreferences()
    SettingsExpander(
        title = stringResource(R.string.settings_lyrics_providers),
        description = stringResource(R.string.settings_lyrics_providers_summary),
        icon = R.drawable.ic_lyrics_search,
        initiallyExpanded = true,
        onReset = if (preferences.order != usual.order || preferences.off != usual.off) ({ viewModel.setLyricsProviders(usual.order, usual.off) }) else null,
    ) {
        SettingSwitch(
            SettingsKeys.LYRICS_WORDS_FIRST, stringResource(R.string.settings_words_first),
            description = stringResource(R.string.settings_words_first_summary),
        )
        LyricsProviderList(preferences) { order, off -> viewModel.setLyricsProviders(order, off) }
    }
}

/** The providers in the user's order, which dragging a row by its handle changes. */
@Composable
internal fun LyricsProviderList(preferences: LyricsPreferences, onChange: (order: List<LyricsProviderId>, off: Set<LyricsProviderId>) -> Unit) {
    // Follows the finger at once; the stored order comes back a moment later.
    var order by remember(preferences.order) { mutableStateOf(preferences.order) }
    var dragged by remember { mutableStateOf<LyricsProviderId?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    var rowHeight by remember { mutableFloatStateOf(0f) }
    val gap = with(LocalDensity.current) { 8.dp.toPx() }
    val scope = rememberCoroutineScope()
    val change by rememberUpdatedState { next: List<LyricsProviderId> -> onChange(next, preferences.off) }
    val up = stringResource(R.string.settings_move_up)
    val down = stringResource(R.string.settings_move_down)

    fun moved(id: LyricsProviderId, by: Int): List<LyricsProviderId> {
        val to = (order.indexOf(id) + by).coerceIn(order.indices)
        return (order - id).toMutableList().apply { add(to, id) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((index, id) in order.withIndex()) key(id) {
            val on = id !in preferences.off
            val shift = if (dragged == id) offset else 0f
            SettingSwitch(
                title = id.label,
                description = stringResource(id.summary),
                checked = on,
                // One provider has to stay, or there would be no lyrics at all.
                enabled = !on || preferences.asked.size > 1,
                onCheckedChange = { checked -> onChange(order, if (checked) preferences.off - id else preferences.off + id) },
                modifier = Modifier.zIndex(if (dragged == id) 1f else 0f).onSizeChanged { rowHeight = it.height.toFloat() }.graphicsLayer { translationY = shift },
                leading = {
                    val label = stringResource(R.string.settings_reorder, id.label)
                    Row(
                        Modifier.padding(end = 14.dp).pointerInput(id) {
                            fun drop() {
                                val from = offset
                                change(order)
                                scope.launch {
                                    Animatable(from).animateTo(0f) { offset = value }
                                    dragged = null
                                }
                            }
                            detectVerticalDragGestures(onDragStart = { dragged = id; offset = 0f }, onDragEnd = ::drop, onDragCancel = ::drop) { _, delta ->
                                offset += delta
                                val step = rowHeight + gap
                                val at = order.indexOf(id)
                                if (offset > step / 2 && at < order.lastIndex) {
                                    order = moved(id, 1)
                                    offset -= step
                                } else if (offset < -step / 2 && at > 0) {
                                    order = moved(id, -1)
                                    offset += step
                                }
                            }
                        }.semantics {
                            contentDescription = label
                            customActions = listOfNotNull(
                                CustomAccessibilityAction(up) { change(moved(id, -1)); true }.takeIf { index > 0 },
                                CustomAccessibilityAction(down) { change(moved(id, 1)); true }.takeIf { index < order.lastIndex },
                            )
                        },
                        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(40.dp), Alignment.Center) { Icon(painterResource(R.drawable.ic_drag_handle), null, Modifier.size(22.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
                        Text("${index + 1}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                        Icon(painterResource(id.icon), null, Modifier.size(22.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
            )
        }
    }
}

private val LyricsProviderId.summary: Int get() = when (this) {
    LyricsProviderId.Unison -> R.string.provider_unison_summary
    LyricsProviderId.LrcRed -> R.string.provider_lrcred_summary
    LyricsProviderId.Lrclib -> R.string.provider_lrclib_summary
}

internal val WritingSystem.label: Int get() = when (this) {
    WritingSystem.Japanese -> R.string.script_japanese
    WritingSystem.Chinese -> R.string.script_chinese
    WritingSystem.Korean -> R.string.script_korean
    WritingSystem.Cyrillic -> R.string.script_cyrillic
    WritingSystem.Greek -> R.string.script_greek
    WritingSystem.Arabic -> R.string.script_arabic
    WritingSystem.Other -> R.string.script_other
}

/** Whether lyrics in other scripts show how they are read, and for which of them. */
@Composable
internal fun RomanizedSetting() {
    val repository = LocalSettingsRepository.current
    val scope = rememberCoroutineScope()
    val key = SettingsKeys.ROMANIZE_SCRIPTS
    val stored by remember(repository) { repository.get(key) }.collectAsStateWithLifecycle(key.defaultValue)
    val chosen = WritingSystem.of(stored)
    SettingsExpander(
        title = stringResource(R.string.settings_romanized),
        description = stringResource(R.string.settings_romanized_summary),
        icon = R.drawable.ic_translate,
        toggleKey = SettingsKeys.ROMANIZE,
    ) { enabled ->
        SettingSwitch(
            SettingsKeys.ROMANIZE_FILL, stringResource(R.string.settings_romanized_fill),
            description = stringResource(R.string.settings_romanized_fill_summary), enabled = enabled,
        )
        for (system in WritingSystem.entries) SettingSwitch(
            title = stringResource(system.label),
            checked = system in chosen,
            enabled = enabled,
            onCheckedChange = { on ->
                val next = if (on) chosen + system else chosen - system
                scope.launch { repository.set(key, WritingSystem.entries.filter { it in next }.joinToString(",") { it.name }) }
            },
        )
    }
}
