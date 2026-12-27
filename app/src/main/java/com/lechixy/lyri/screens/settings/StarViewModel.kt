package com.lechixy.lyri.screens.settings

import kotlinx.coroutines.delay
import com.lechixy.lyri.components.StarDialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.data.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** Asks once for a star on GitHub, after the app was opened on several days. */
@HiltViewModel
class StarViewModel @Inject constructor(private val settings: SettingsRepository) : ViewModel() {
    private val due = MutableStateFlow(false)
    /** Not after a star was given on the About page either. */
    val ask = combine(due, settings.get(SettingsKeys.STAR_ASKED)) { due, asked -> due && !asked }

    /** Call each time the app comes to the front. */
    fun opened() {
        viewModelScope.launch { due.value = settings.recordDayForStar(LocalDate.now()) }
    }

    /** The question is on the screen, so it never comes again. */
    fun asked() {
        viewModelScope.launch { settings.set(SettingsKeys.STAR_ASKED, true) }
    }
}

/** How long a page is left alone before the question comes up on it. */
private const val SETTLE_MS = 1_500L

/** Shows the question once the app is [free] for it. */
@Composable
internal fun StarHost(star: StarViewModel = hiltViewModel(), free: Boolean) {
    val ask by star.ask.collectAsStateWithLifecycle(false)
    var shown by rememberSaveable { mutableStateOf(false) }
    LifecycleStartEffect(star) {
        if (!shown) star.opened()
        onStopOrDispose { }
    }
    LaunchedEffect(ask, free) {
        if (!ask || !free || shown) return@LaunchedEffect
        delay(SETTLE_MS)
        shown = true
        star.asked()
    }
    if (shown) StarDialog { shown = false }
}
