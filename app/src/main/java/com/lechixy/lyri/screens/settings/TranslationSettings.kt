package com.lechixy.lyri.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lechixy.lyri.R
import com.lechixy.lyri.components.PredictiveAlertDialog
import com.lechixy.lyri.components.settings.SettingAction
import com.lechixy.lyri.components.settings.SettingDropdown
import com.lechixy.lyri.components.settings.SettingSwitch
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.data.translate.TranslationLanguages
import com.lechixy.lyri.data.translate.TranslationSource
import com.lechixy.lyri.screens.nowplaying.LANGUAGE_MB
import com.lechixy.lyri.screens.nowplaying.LanguageDownloadLine
import com.lechixy.lyri.screens.nowplaying.languageNames
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.Collator
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LanguagesViewModel @Inject constructor(private val translation: TranslationSource) : ViewModel() {
    /** Null until they are known. */
    val languages: StateFlow<Set<String>?> = translation.downloaded.catch { emit(emptySet()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete(language: String) {
        viewModelScope.launch {
            try {
                translation.delete(language)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // It stays in the list, and can be tried again.
            }
        }
    }
}

/** Whether lyrics are translated, into which language, and what is on the device for it. */
@Composable
internal fun TranslationSettings() {
    val locale = LocalConfiguration.current.locales[0]
    val names = remember(locale) {
        TranslationLanguages.map { it to languageNames(setOf(it), locale) }.sortedWith(compareBy(Collator.getInstance(locale)) { it.second })
    }
    var listing by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingSwitch(
            SettingsKeys.TRANSLATE, stringResource(R.string.settings_translate),
            description = stringResource(R.string.settings_translate_summary), icon = R.drawable.ic_language,
        )
        LanguageDownloadLine(MaterialTheme.colorScheme.primary, Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
        SettingDropdown(
            SettingsKeys.TRANSLATE_TO, stringResource(R.string.settings_translate_to),
            options = listOf("" to stringResource(R.string.settings_translate_to_app)) + names, icon = R.drawable.ic_translate,
        )
        SettingAction(
            stringResource(R.string.settings_languages), { listing = true },
            description = stringResource(R.string.settings_languages_summary), icon = R.drawable.ic_download,
        )
    }
    if (listing) LanguagesDialog { listing = false }
}

@Composable
private fun LanguagesDialog(viewModel: LanguagesViewModel = hiltViewModel(), onDismiss: () -> Unit) {
    val languages by viewModel.languages.collectAsStateWithLifecycle()
    DownloadedLanguages(languages, viewModel::delete, onDismiss)
}

/** The [languages] on the device, each with a way to delete it; null while they are looked up. */
@Composable
internal fun DownloadedLanguages(languages: Set<String>?, onDelete: (String) -> Unit, onDismiss: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    PredictiveAlertDialog(
        onDismiss,
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.action_close)) } },
        title = { Text(stringResource(R.string.settings_languages)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                if (languages != null) Text(stringResource(if (languages.isEmpty()) R.string.languages_none else R.string.languages_note))
                languages.orEmpty().map { it to languageNames(setOf(it), locale) }.sortedBy { it.second }.forEach { (language, name) ->
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.languages_size, LANGUAGE_MB), style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton({ onDelete(language) }) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.languages_delete, name)) }
                    }
                }
            }
        },
    )
}
