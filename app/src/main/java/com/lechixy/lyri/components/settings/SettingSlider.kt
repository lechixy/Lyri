package com.lechixy.lyri.components.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lechixy.lyri.data.settings.LocalSettingsRepository
import com.lechixy.lyri.data.settings.SettingKey
import java.text.NumberFormat
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** The percent that a slider stops at: every fifth. */
private const val STEP = 5

internal fun steppedPercent(value: Float, range: IntRange): Int = ((value / STEP).roundToInt() * STEP).coerceIn(range)

/** A name, its [percent], and the slider that changes it while it is dragged. */
@Composable
internal fun PercentSlider(
    title: String, percent: Int, range: IntRange, onChange: (Int) -> Unit, enabled: Boolean, accent: Color, content: Color, style: TextStyle, modifier: Modifier = Modifier,
) {
    // What is stored follows the finger a little later, and must not pull the slider back.
    var dragged by remember { mutableStateOf<Int?>(null) }
    var released by remember { mutableStateOf(true) }
    LaunchedEffect(percent, released) { if (released && dragged == percent) dragged = null }
    val shown = dragged ?: percent
    val share = NumberFormat.getPercentInstance().format(shown / 100.0)
    val tint = content.copy(alpha = if (enabled) 0.86f else 0.36f)
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(title, color = tint, style = style)
            Text(share, color = tint, style = style)
        }
        Slider(
            shown.toFloat(),
            {
                val next = steppedPercent(it, range)
                released = false
                if (next != shown) {
                    dragged = next
                    onChange(next)
                }
            },
            Modifier.height(36.dp).semantics {
                contentDescription = title
                stateDescription = share
            },
            enabled, range.first.toFloat()..range.last.toFloat(), onValueChangeFinished = { released = true },
            colors = SliderDefaults.colors(
                thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = accent.copy(alpha = 0.24f),
                disabledThumbColor = content.copy(alpha = 0.3f), disabledActiveTrackColor = content.copy(alpha = 0.2f), disabledInactiveTrackColor = content.copy(alpha = 0.1f),
            ),
        )
    }
}

/** A setting in percent. */
@Composable
fun SettingSlider(key: SettingKey<Int>, title: String, range: IntRange, enabled: Boolean = true) {
    val repository = LocalSettingsRepository.current
    val scope = rememberCoroutineScope()
    val value by remember(repository, key) { repository.get(key) }.collectAsStateWithLifecycle(key.defaultValue)
    SettingsCardSurface(Modifier, MaterialTheme.colorScheme.surfaceContainerLow, settingsOutlineColor) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            PercentSlider(
                title, value, range, { scope.launch { repository.set(key, it) } }, enabled, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onSurface,
                MaterialTheme.typography.bodyLarge, Modifier.weight(1f),
            )
            if (value != key.defaultValue) SettingResetButton(title, { scope.launch { repository.reset(key) } }, enabled)
        }
    }
}
