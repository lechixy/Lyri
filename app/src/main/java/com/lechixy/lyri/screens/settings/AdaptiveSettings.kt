package com.lechixy.lyri.screens.settings

import androidx.compose.ui.draw.clipToBounds
import com.lechixy.lyri.components.backExit
import com.lechixy.lyri.components.backEnter
import com.lechixy.lyri.components.PageBackMotion
import com.lechixy.lyri.components.BackPage
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.lechixy.lyri.R
import com.lechixy.lyri.components.LocalLyriChrome
import com.lechixy.lyri.components.belowTopBar
import com.lechixy.lyri.components.navigationEnter
import com.lechixy.lyri.components.navigationExit
import com.lechixy.lyri.components.navigationPopEnter
import com.lechixy.lyri.components.navigationPopExit
import com.lechixy.lyri.components.settings.SettingsContentWidth

internal val LocalSettingsSplitPane = staticCompositionLocalOf { false }

private const val OVERVIEW = "settings-overview"
private const val SEARCH = "settings-search"

/** Room for the search field above the pages of a narrow window. */
private val SearchFieldHeight = 72.dp

@Composable
internal fun SettingsHost(
    releaseViewModel: ReleaseViewModel?,
    viewModel: SettingsViewModel,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val overview = route == null || route == OVERVIEW
    val searching = route == SEARCH
    val selected = SettingsDestinations.entries.firstOrNull { it.name == route }
        ?: SettingsDestinations.ABOUT
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val destinations = SettingsDestinations.entries
    val back: () -> Unit = {
        focus.clearFocus()
        nav.popBackStack()
    }
    // The open tab again leads from a page inside it back to its own page.
    val chrome = LocalLyriChrome.current
    DisposableEffect(chrome, overview) {
        chrome?.onBack = if (overview) null else ({ nav.popBackStack(OVERVIEW, inclusive = false) })
        onDispose { chrome?.onBack = null }
    }

    BoxWithConstraints(Modifier.fillMaxSize().belowTopBar()) {
        val wide = maxWidth >= 640.dp
        val openSection: (SettingsDestinations) -> Unit = { section ->
            focus.clearFocus()
            if (wide && section == SettingsDestinations.ABOUT) {
                nav.popBackStack(OVERVIEW, inclusive = false)
            } else if (route != section.name) {
                nav.navigate(section.name) {
                    popUpTo(OVERVIEW)
                    launchSingleTop = true
                }
            }
        }
        val updateQuery: (String) -> Unit = { text ->
            if (text.isBlank()) {
                if (searching) nav.popBackStack()
            } else {
                query = text
                if (!searching) nav.navigate(SEARCH) { launchSingleTop = true }
            }
        }
        val paneIsWide by rememberUpdatedState(wide)
        val selectSection by rememberUpdatedState(openSection)
        val currentBack by rememberUpdatedState(back)
        Row(Modifier.fillMaxSize()) {
            if (wide) {
                Surface(Modifier.width(248.dp).fillMaxHeight()) {
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsSearchField(if (searching) query else "", updateQuery) { keyboard?.hide() }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(destinations, key = { it.name }) { section ->
                                NavigationDrawerItem(
                                    label = { Text(stringResource(section.titleRes)) },
                                    selected = !searching && selected == section,
                                    onClick = { openSection(section) },
                                    icon = { Icon(painterResource(section.icon), null) },
                                )
                            }
                        }
                    }
                }
                VerticalDivider()
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                CompositionLocalProvider(LocalSettingsSplitPane provides wide) {
                    PageBackMotion(nav) {
                        NavHost(
                            navController = nav,
                            startDestination = OVERVIEW,
                            modifier = Modifier.fillMaxSize().clipToBounds(),
                            enterTransition = { navigationEnter() },
                            exitTransition = { navigationExit() },
                            popEnterTransition = { navigationPopEnter() },
                            popExitTransition = { navigationPopExit() },
                            predictivePopEnterTransition = { _ -> backEnter() },
                            predictivePopExitTransition = { _ -> backExit() },
                        ) {
                            composable(OVERVIEW) { BackPage {
                                if (paneIsWide) SettingsAboutScreen(releaseViewModel, currentBack)
                                else Box(Modifier.padding(top = SearchFieldHeight)) { SettingsOverview(destinations, selectSection, releaseViewModel, currentBack) }
                            } }
                            composable(SEARCH) { BackPage {
                                Box(Modifier.padding(top = if (paneIsWide) 0.dp else SearchFieldHeight)) {
                                    SettingsSearchScreen(query, viewModel, currentBack) { selectSection(SettingsDestinations.ABOUT) }
                                }
                            } }
                            SettingsDestinations.entries.forEach { section ->
                                composable(section.name) { BackPage {
                                    when (section) {
                                        SettingsDestinations.ABOUT -> SettingsAboutScreen(releaseViewModel, currentBack)
                                        else -> SettingsCategoryScreen(section, viewModel, currentBack)
                                    }
                                } }
                            }
                        }
                    }
                }
                // Over the pages that leave room for it, so a page that opens or closes is not pushed down by it.
                // It waits until the page that closes is out of its way.
                androidx.compose.animation.AnimatedVisibility(!wide && (overview || searching), enter = fadeIn(tween(200, delayMillis = 260)), exit = fadeOut(tween(150))) {
                    Box(Modifier.fillMaxWidth().height(SearchFieldHeight), contentAlignment = Alignment.Center) {
                        Box(Modifier.widthIn(max = SettingsContentWidth).fillMaxWidth().padding(horizontal = 16.dp)) {
                            SettingsSearchField(if (searching) query else "", updateQuery) { keyboard?.hide() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSearchField(query: String, onQueryChange: (String) -> Unit, onSearch: () -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.settings_search)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton(onClick = { onQueryChange("") }) {
                Icon(painterResource(R.drawable.ic_close),
                    stringResource(R.string.settings_clear_search))
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
    )
}
