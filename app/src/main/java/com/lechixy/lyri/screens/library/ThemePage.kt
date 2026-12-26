package com.lechixy.lyri.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.lechixy.lyri.R
import com.lechixy.lyri.components.PredictiveAlertDialog
import com.lechixy.lyri.components.settings.SettingAction
import com.lechixy.lyri.components.settings.SettingCard
import com.lechixy.lyri.components.settings.SettingSwitch
import com.lechixy.lyri.components.settings.SettingsCardSurface
import com.lechixy.lyri.components.settings.SettingsContentWidth
import com.lechixy.lyri.components.settings.SettingsTopBar
import com.lechixy.lyri.screens.nowplaying.cssColor
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionSheet
import com.lechixy.lyri.screens.nowplaying.palette
import com.lechixy.lyri.screens.settings.SettingsGroupTitle

private enum class Editing { Start, Middle, End, Motion, Letters, Name, Remove }

/** One theme: how it looks and moves, and its words. Every change is kept at once. */
@Composable
internal fun ThemePage(theme: LibraryTheme, viewModel: LibraryViewModel, onBack: () -> Unit) {
    var editing by rememberSaveable(theme.id) { mutableStateOf<Editing?>(null) }
    val turkish = LocalConfiguration.current.locales[0].language == "tr"
    val sheet = rememberMotionSheet()
    val style = theme.style
    val palette = style.palette()
    val none = stringResource(R.string.library_letters_none)
    val standard = stringResource(R.string.library_motion_default)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        SettingsTopBar(theme.name, onBack) {
            if (theme.own) TextButton({ editing = Editing.Name }) { Text(stringResource(R.string.library_rename)) }
            if (theme.own || theme.changed) TextButton({ editing = Editing.Remove }) { Text(stringResource(if (theme.own) R.string.library_delete else R.string.library_reset)) }
        }
        LazyColumn(
            Modifier.widthIn(max = SettingsContentWidth).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item("preview") { ThemePreview(theme.sample(turkish), theme.id, style, theme.particles, Modifier.fillMaxWidth()) }
            item("enabled") {
                SettingSwitch(stringResource(R.string.library_enabled), theme.enabled, { viewModel.setEnabled(theme, it) }, description = stringResource(R.string.library_enabled_summary))
            }
            item("look") { SettingsGroupTitle(stringResource(R.string.library_look)) }
            item("colours") {
                SettingCard(stringResource(R.string.library_colours), icon = R.drawable.ic_palette, action = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Swatch(palette?.start, stringResource(R.string.library_colour_start)) { editing = Editing.Start }
                        Swatch(palette?.middle, stringResource(R.string.library_colour_middle)) { editing = Editing.Middle }
                        Swatch(palette?.end, stringResource(R.string.library_colour_end)) { editing = Editing.End }
                    }
                })
            }
            item("particles") {
                SettingSwitch(stringResource(R.string.library_symbols), theme.particles, { viewModel.setLook(theme, particles = it) }, description = stringResource(R.string.library_symbols_summary), icon = R.drawable.ic_wand_stars)
            }
            item("motion") {
                SettingAction(
                    stringResource(R.string.library_motion), { editing = Editing.Motion }, description = style.motion?.let(::readableId) ?: standard,
                    icon = R.drawable.ic_star_sync, enabled = theme.particles,
                )
            }
            val written = sheet?.motion(style.motion)?.let { it.before?.glyph == true || it.after?.glyph == true } == true
            if (theme.particles && written) item("symbols") { SymbolFields(theme, viewModel) }
            item("letters") {
                SettingAction(
                    stringResource(R.string.library_letters), { editing = Editing.Letters }, description = style.letters?.let(::readableId) ?: none,
                    icon = R.drawable.ic_lyrics_timing, enabled = theme.particles,
                )
            }
            item("own-title") { SettingsGroupTitle(stringResource(R.string.library_own_words)) }
            item("own-words") { OwnWords(theme, viewModel) }
            if (theme.words.isNotEmpty()) {
                item("words-title") { SettingsGroupTitle(stringResource(R.string.library_builtin_words)) }
                item("words") { BuiltinWords(theme, viewModel) }
            }
        }
    }
    val close = { editing = null }
    when (val open = editing) {
        null -> Unit
        Editing.Start -> ColourDialog(palette?.start ?: Color.White, close) { viewModel.setLook(theme, style.copy(colors = listOf(it, style.colors.last()))) }
        Editing.End -> ColourDialog(palette?.end ?: Color.White, close) { viewModel.setLook(theme, style.copy(colors = listOf(style.colors.first(), it))) }
        Editing.Middle -> ColourDialog(
            palette?.middle ?: Color.White, close,
            onAutomatic = if (style.middle != null) ({ viewModel.setLook(theme, style.copy(middle = null)) }) else null,
        ) { viewModel.setLook(theme, style.copy(middle = it)) }
        Editing.Motion, Editing.Letters -> {
            val letters = open == Editing.Letters
            // The burst has a name of its own in the sheet; a theme without a motion plays it.
            val names = (if (letters) sheet?.letterNames else sheet?.names?.minus("default")).orEmpty().sorted()
            fun with(name: String?) = if (letters) style.copy(letters = name) else style.copy(motion = name)
            ChoiceDialog(
                stringResource(if (letters) R.string.library_letters else R.string.library_motion),
                listOf(null to if (letters) none else standard) + names.map { it to readableId(it) }, if (letters) style.letters else style.motion, close,
                { viewModel.setLook(theme, with(it)) },
            ) { chosen, modifier -> ThemePreview(theme.sample(turkish), theme.id, with(chosen), theme.particles, modifier, 136.dp) }
        }
        Editing.Name -> NameDialog(stringResource(R.string.library_rename), theme.name, close) { viewModel.rename(theme, it) }
        Editing.Remove -> PredictiveAlertDialog(
            close,
            confirmButton = {
                TextButton({
                    close()
                    viewModel.reset(theme)
                    if (theme.own) onBack()
                }) { Text(stringResource(if (theme.own) R.string.library_delete else R.string.library_reset)) }
            },
            title = { Text(theme.name) },
            text = { Text(stringResource(if (theme.own) R.string.library_delete_message else R.string.library_reset_message)) },
            dismissButton = { TextButton(close) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun Swatch(color: Color?, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(color ?: Color.Transparent).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    )
}

@Composable
private fun SymbolFields(theme: LibraryTheme, viewModel: LibraryViewModel) {
    SettingsCardSurface {
        Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
            repeat(2) { index ->
                // The field keeps its own text: what is stored comes back a moment later than it is typed.
                var text by rememberSaveable(theme.id) { mutableStateOf(theme.style.symbols.getOrElse(index) { "" }) }
                OutlinedTextField(
                    text,
                    { typed ->
                        text = typed.trim().take(8)
                        viewModel.setLook(theme, theme.style.copy(symbols = List(2) { if (it == index) text else theme.style.symbols.getOrElse(it) { "" } }))
                    },
                    Modifier.weight(1f), label = { Text(stringResource(R.string.library_symbol, index + 1)) }, singleLine = true,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OwnWords(theme: LibraryTheme, viewModel: LibraryViewModel) {
    var text by rememberSaveable(theme.id) { mutableStateOf("") }
    var refused by remember(theme.id) { mutableStateOf(false) }
    val owner = if (text.isBlank()) null else viewModel.ownerOf(text, theme)
    fun add() {
        if (text.isBlank()) return
        refused = !viewModel.addKeyword(theme, text)
        if (!refused) text = ""
    }
    SettingsCardSurface {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            OutlinedTextField(
                text,
                {
                    text = it.take(60)
                    refused = false
                },
                Modifier.fillMaxWidth(), singleLine = true, isError = refused, label = { Text(stringResource(R.string.library_add_word)) },
                supportingText = {
                    Text(
                        when {
                            refused -> stringResource(R.string.library_word_refused)
                            owner != null -> stringResource(R.string.library_word_moves, owner.name)
                            else -> stringResource(R.string.library_word_hint)
                        },
                    )
                },
                trailingIcon = { IconButton(::add, enabled = text.isNotBlank()) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.library_add_word)) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                theme.keywords.forEach { word ->
                    val remove = stringResource(R.string.library_remove_word, word)
                    InputChip(
                        true, { viewModel.removeKeyword(word) }, { Text(word) }, Modifier.semantics { contentDescription = remove },
                        trailingIcon = { Icon(painterResource(R.drawable.ic_close), null, Modifier.size(18.dp)) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuiltinWords(theme: LibraryTheme, viewModel: LibraryViewModel) {
    SettingsCardSurface {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(stringResource(R.string.library_builtin_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                theme.words.forEach { word ->
                    val on = word !in theme.off
                    FilterChip(on, { viewModel.setWord(word, !on) }, { Text(word.label) })
                }
            }
        }
    }
}

/** Chooses a motion: the one that is tapped plays above the list at once, and is kept with "done". */
@Composable
private fun ChoiceDialog(
    title: String, options: List<Pair<String?, String>>, current: String?, onDismiss: () -> Unit, onChoose: (String?) -> Unit,
    preview: @Composable (chosen: String?, Modifier) -> Unit,
) {
    var chosen by rememberSaveable { mutableStateOf(current) }
    val list = rememberLazyListState(options.indexOfFirst { it.first == current }.coerceAtLeast(0))
    // On a phone held sideways the two stand beside each other.
    val low = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < 480.dp
    PredictiveAlertDialog(
        onDismiss,
        confirmButton = {
            TextButton({
                onDismiss()
                if (chosen != current) onChoose(chosen)
            }) { Text(stringResource(R.string.lyrics_timing_done)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        title = { Text(title) },
        text = {
            @Composable
            fun choices(modifier: Modifier) = LazyColumn(modifier.selectableGroup(), list) {
                items(options, key = { it.first.orEmpty() }) { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).selectable(value == chosen, role = Role.RadioButton) { chosen = value },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(value == chosen, null, Modifier.padding(12.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if (low) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                preview(chosen, Modifier.weight(1f))
                choices(Modifier.weight(1f))
            } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                preview(chosen, Modifier.fillMaxWidth())
                choices(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 360.dp))
            }
        },
    )
}

/** "#rrggbb", as the themes write their colours. */
internal fun Color.css(): String = "#%06x".format(java.util.Locale.ROOT, toArgb() and 0xFFFFFF)

@Composable
private fun ColourDialog(initial: Color, onDismiss: () -> Unit, onAutomatic: (() -> Unit)? = null, onDone: (String) -> Unit) {
    val start = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) } }
    var hue by rememberSaveable { mutableFloatStateOf(start[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(start[1]) }
    var brightness by rememberSaveable { mutableFloatStateOf(start[2]) }
    var text by rememberSaveable { mutableStateOf(initial.css()) }
    val typed = cssColor(text)?.takeIf { text.length == 7 }
    fun slide() { text = Color.hsv(hue, saturation, brightness).css() }
    PredictiveAlertDialog(
        onDismiss,
        confirmButton = {
            TextButton({
                onDismiss()
                onDone(text.lowercase())
            }, enabled = typed != null) { Text(stringResource(R.string.lyrics_timing_done)) }
        },
        title = { Text(stringResource(R.string.library_colour)) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(56.dp).clip(CircleShape).background(typed ?: Color.Transparent).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                    OutlinedTextField(
                        text,
                        { value ->
                            text = ("#" + value.filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }).take(7)
                            if (text.length == 7) cssColor(text)?.let { color ->
                                val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(color.toArgb(), it) }
                                hue = hsv[0]
                                saturation = hsv[1]
                                brightness = hsv[2]
                            }
                        },
                        Modifier.weight(1f), singleLine = true, isError = typed == null, label = { Text(stringResource(R.string.library_colour_code)) },
                    )
                }
                @Composable
                fun slider(label: Int, value: Float, range: ClosedFloatingPointRange<Float>, change: (Float) -> Unit) {
                    val name = stringResource(label)
                    Text(name, Modifier.padding(top = 12.dp))
                    Slider(value, {
                        change(it)
                        slide()
                    }, Modifier.semantics { contentDescription = name }, valueRange = range)
                }
                slider(R.string.library_hue, hue, 0f..360f) { hue = it }
                slider(R.string.library_saturation, saturation, 0f..1f) { saturation = it }
                slider(R.string.library_brightness, brightness, 0f..1f) { brightness = it }
            }
        },
        dismissButton = {
            if (onAutomatic != null) TextButton({
                onDismiss()
                onAutomatic()
            }) { Text(stringResource(R.string.library_colour_automatic)) }
            TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
