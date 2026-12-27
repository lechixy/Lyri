package com.lechixy.lyri.screens.library

import androidx.compose.ui.draw.clipToBounds
import com.lechixy.lyri.components.backExit
import com.lechixy.lyri.components.backEnter
import com.lechixy.lyri.components.PageBackMotion
import com.lechixy.lyri.components.BackPage
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.lechixy.lyri.R
import com.lechixy.lyri.components.LocalLyriChrome
import com.lechixy.lyri.components.PredictiveAlertDialog
import com.lechixy.lyri.components.belowTopBar
import com.lechixy.lyri.components.navigationEnter
import com.lechixy.lyri.components.navigationExit
import com.lechixy.lyri.components.navigationPopEnter
import com.lechixy.lyri.components.navigationPopExit
import com.lechixy.lyri.components.settings.SettingAction
import com.lechixy.lyri.components.settings.SettingsCardSurface
import com.lechixy.lyri.components.settings.SettingsTopBar
import com.lechixy.lyri.data.emphasis.normalize
import com.lechixy.lyri.screens.settings.LocalSettingsSplitPane

private const val START = "start"
private const val TRY = "try"
private const val FAVORITES = "favorites"
private const val THEME = "theme/{id}"

/** The lyric themes: beside the open one on a wide window, or as a page of their own. */
@Composable
fun LibraryScreen(viewModel: LibraryViewModel = hiltViewModel()) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val inside = route != null && route != START
    val chrome = LocalLyriChrome.current
    DisposableEffect(chrome, inside) {
        chrome?.onBack = if (inside) ({ nav.popBackStack(START, inclusive = false) }) else null
        onDispose { chrome?.onBack = null }
    }
    val focus = LocalFocusManager.current
    val back: () -> Unit = {
        focus.clearFocus()
        nav.popBackStack(START, inclusive = false)
    }
    val open: (String) -> Unit = { target ->
        focus.clearFocus()
        nav.navigate(target) {
            popUpTo(START)
            launchSingleTop = true
        }
    }
    val list = rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxSize().belowTopBar()) {
        val wide = maxWidth >= 720.dp
        val paneIsWide by rememberUpdatedState(wide)
        val selected = if (wide && route == THEME) entry?.arguments?.getString("id") else null
        Row(Modifier.fillMaxSize()) {
            if (wide) {
                ThemeList(viewModel, list, selected, onTry = null, { open(FAVORITES) }, { open("theme/$it") }, Modifier.width(380.dp).fillMaxHeight())
                VerticalDivider()
            }
            CompositionLocalProvider(LocalSettingsSplitPane provides wide) {
                PageBackMotion(nav) {
                    NavHost(
                        nav, startDestination = START, modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds(),
                        enterTransition = { navigationEnter() }, exitTransition = { navigationExit() },
                        popEnterTransition = { navigationPopEnter() }, popExitTransition = { navigationPopExit() },
                        predictivePopEnterTransition = { _ -> backEnter() },
                        predictivePopExitTransition = { _ -> backExit() },
                    ) {
                        composable(START) { BackPage {
                            if (paneIsWide) TryPage(viewModel, back) { open("theme/$it") }
                            else ThemeList(viewModel, list, null, onTry = { open(TRY) }, { open(FAVORITES) }, { open("theme/$it") }, Modifier.fillMaxSize())
                        } }
                        composable(TRY) { BackPage { TryPage(viewModel, back) { open("theme/$it") } } }
                        composable(FAVORITES) { BackPage { FavoritesPage(back) } }
                        composable(THEME) { page -> BackPage {
                            val themes by viewModel.themes.collectAsStateWithLifecycle()
                            val id = page.arguments?.getString("id")
                            val theme = themes?.firstOrNull { it.id == id }
                            // A theme that is deleted stays on its page until that has closed.
                            var last by remember { mutableStateOf(theme) }
                            if (theme != null) last = theme
                            last?.let { ThemePage(it, viewModel, back) }
                        } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeList(
    viewModel: LibraryViewModel, state: LazyListState, selected: String?,
    onTry: (() -> Unit)?, onFavorites: () -> Unit, onOpen: (String) -> Unit, modifier: Modifier,
) {
    val themes by viewModel.themes.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var naming by rememberSaveable { mutableStateOf(false) }
    val groups = remember(themes) { themes.orEmpty().filter { !it.own }.map { it.group }.distinct() }
    // A filter whose last theme is gone would leave an empty list with nothing to switch off.
    val hasOwn = themes?.any { it.own } == true
    val hasChanged = themes?.any { it.changed } == true
    val current = filter.takeUnless { (it == OWN && !hasOwn) || (it == CHANGED && !hasChanged) }
    val shown = remember(themes, query, current) {
        val text = normalize(query.trim())
        themes?.filter {
            when (current) {
                null -> true
                OWN -> it.own
                CHANGED -> it.changed
                else -> it.group == current
            } && it.matches(text)
        }
    }
    var filtered by remember { mutableStateOf(query to current) }
    LaunchedEffect(query, current) {
        if (filtered != query to current) state.scrollToItem(0)
        filtered = query to current
    }
    Scaffold(
        modifier, containerColor = androidx.compose.ui.graphics.Color.Transparent,
        floatingActionButton = {
            ExtendedFloatingActionButton({ naming = true }) {
                Icon(painterResource(R.drawable.ic_add), null)
                Text(stringResource(R.string.library_new_theme), Modifier.padding(start = 8.dp))
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            OutlinedTextField(
                query, { query = it }, Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), singleLine = true,
                placeholder = { Text(stringResource(R.string.library_search)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                trailingIcon = if (query.isEmpty()) null else ({
                    IconButton({ query = "" }) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.settings_clear_search)) }
                }),
            )
            Row(Modifier.widthIn(max = 840.dp).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                @Composable
                fun chip(value: String?, label: String) = FilterChip(current == value, { filter = value }, { Text(label) })
                chip(null, stringResource(R.string.library_all))
                if (hasOwn) chip(OWN, stringResource(R.string.library_own))
                if (hasChanged) chip(CHANGED, stringResource(R.string.library_changed))
                groups.forEach { chip(it, groupName(it)) }
            }
            shown?.let { ResultCount(it, normalize(query.trim()), Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) }
            LazyColumn(
                Modifier.widthIn(max = 840.dp).weight(1f), state,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (query.isEmpty() && current == null) item("favorites") {
                    SettingAction(stringResource(R.string.favorites), onFavorites, description = stringResource(R.string.favorites_summary), icon = R.drawable.ic_heart_filled)
                }
                if (onTry != null && query.isEmpty() && current == null) item("try") {
                    SettingAction(stringResource(R.string.library_try), onTry, description = stringResource(R.string.library_try_summary), icon = R.drawable.ic_wand_stars)
                }
                items(shown.orEmpty(), key = { it.id }) { ThemeRow(it, it.id == selected) { onOpen(it.id) } }
                if (shown?.isEmpty() == true) item("empty") {
                    Text(stringResource(R.string.library_empty), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (naming) NameDialog(stringResource(R.string.library_new_theme), "", { naming = false }) { viewModel.create(it, onOpen) }
}

/** How many themes the list shows and how many words they have; in a search, how many of those words match. */
@Composable
private fun ResultCount(themes: List<LibraryTheme>, query: String, modifier: Modifier) {
    val words = remember(themes, query) { themes.sumOf { it.matchingWords(query) } }
    Text(
        listOf(
            pluralStringResource(R.plurals.library_themes, themes.size, themes.size),
            pluralStringResource(if (query.isEmpty()) R.plurals.library_words else R.plurals.library_matching_words, words, words),
        ).joinToString(" · "),
        modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ThemeRow(theme: LibraryTheme, selected: Boolean, onClick: () -> Unit) {
    val turkish = LocalConfiguration.current.locales[0].language == "tr"
    SettingsCardSurface(
        Modifier.semantics { this.selected = selected },
        containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ThemeSample(theme.sample(turkish), theme.style, Modifier.size(116.dp, 56.dp).alpha(if (theme.enabled) 1f else 0.4f))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(theme.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val state = when {
                    !theme.enabled -> stringResource(R.string.option_off)
                    theme.changed -> stringResource(R.string.library_is_changed)
                    else -> null
                }
                Text(
                    listOfNotNull(pluralStringResource(R.plurals.library_words, theme.wordCount, theme.wordCount), state).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Asks for a name; [onDone] gets one that is not blank. */
@Composable
internal fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    PredictiveAlertDialog(
        onDismiss,
        confirmButton = {
            TextButton({
                onDismiss()
                onDone(name)
            }, enabled = name.isNotBlank()) { Text(stringResource(R.string.lyrics_timing_done)) }
        },
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.library_name)) }) },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** A line of the user's own, with the words the engine finds in it. */
@Composable
private fun TryPage(viewModel: LibraryViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val themes by viewModel.themes.collectAsStateWithLifecycle()
    val example = stringResource(R.string.library_try_example)
    var text by rememberSaveable { mutableStateOf(example) }
    Column(Modifier.fillMaxSize()) {
        SettingsTopBar(stringResource(R.string.library_try), onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            item("field") {
                OutlinedTextField(
                    text, { text = it.replace('\n', ' ').take(200) }, Modifier.widthIn(max = 808.dp).fillMaxWidth(),
                    label = { Text(stringResource(R.string.library_try_field)) },
                )
            }
            item("line") { TriedLine(text, themes.orEmpty(), viewModel, onOpen, Modifier.widthIn(max = 808.dp).fillMaxWidth()) }
        }
    }
}

/** The site's names for the groups, in the user's language. A group this version does not know shows as it is. */
@Composable
internal fun groupName(group: String): String {
    val names = androidx.compose.ui.res.stringArrayResource(R.array.library_groups)
    val index = GroupIds.indexOf(group)
    return when {
        index >= 0 -> names[index]
        // One group took over a note from the site's source instead of a heading.
        group.length > 40 -> stringResource(R.string.library_group_other)
        else -> group
    }
}

private val GroupIds = listOf(
    "Classic", "Expanded", "World and places", "Distance and discovery", "Reactions", "Action and conflict", "Weather and horizon", "Body and sensation",
    "Intimacy", "Breath and voice", "City and roads", "Family and people", "Dream and unease", "Wings and fireflies", "Motion and rest", "Speech and replies",
    "Taste and texture", "Sky", "Memory", "Music", "Tears", "Fabric and scent", "Folklore and prophecy", "Writing and letters", "Light and shadow",
    "Freedom and fate", "Flavors", "Time", "Sea", "First dates and weddings", "Inner conflict", "Horizons", "Doors and thresholds", "Counting", "Separation",
    "Promises and trust", "Longing", "Recovery", "Protection",
)
