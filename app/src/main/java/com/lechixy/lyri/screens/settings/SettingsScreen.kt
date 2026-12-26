package com.lechixy.lyri.screens.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lechixy.lyri.R
import com.lechixy.lyri.components.ColoredAppText
import com.lechixy.lyri.components.ReleaseDialog
import com.lechixy.lyri.components.animatedCreatorCard
import com.lechixy.lyri.components.releaseDateLabel
import com.lechixy.lyri.components.settings.SettingCard
import com.lechixy.lyri.components.settings.SettingsContentWidth
import com.lechixy.lyri.data.releases.GitHubRelease
import com.lechixy.lyri.data.releases.ReleaseConfig
import com.lechixy.lyri.data.releases.ReleaseDialogMode
import com.lechixy.lyri.data.releases.ReleaseDialogRequest
import com.lechixy.lyri.util.AppUtils.getVersionAndInfo
import java.time.Instant

enum class SettingsDestinations(val titleRes: Int, val descriptionRes: Int, val icon: Int) {
    ABOUT(R.string.settings_about, R.string.settings_about_summary, R.drawable.ic_info),
    GENERAL(R.string.settings_general, R.string.settings_general_summary, R.drawable.ic_language),
    SOURCE(R.string.settings_source, R.string.settings_source_summary, R.drawable.ic_music_note),
    APPEARANCE(R.string.settings_appearance, R.string.settings_appearance_summary, R.drawable.ic_palette),
    FLOATING(R.string.settings_floating, R.string.settings_floating_summary, R.drawable.ic_apps),
    LIBRARY(R.string.nav_library, R.string.settings_library_summary, R.drawable.ic_nav_library),
}

/** The settings tab, as in Kicker: the sections with About below them, or beside them on a wide window. */
@Composable
fun SettingsScreen(releases: ReleaseViewModel, viewModel: SettingsViewModel = hiltViewModel()) {
    // On start, not on resume: a page resumes only once it has finished opening.
    LifecycleStartEffect(viewModel) {
        viewModel.refresh()
        onStopOrDispose { }
    }
    SettingsHost(releases, viewModel)
}


@Composable
internal fun SettingsOverview(
    destinations: List<SettingsDestinations>,
    onSelect: (SettingsDestinations) -> Unit,
    releaseViewModel: ReleaseViewModel?,
    onBack: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val columns = ((maxWidth.coerceAtMost(SettingsContentWidth).value - 16f) / 268f).toInt().coerceAtLeast(1)
        SettingsAboutScreen(releaseViewModel, onBack) {
            items(destinations.filter { it != SettingsDestinations.ABOUT }.chunked(columns), key = { it.first().name }) { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { section ->
                        SettingCard(stringResource(section.titleRes), description = stringResource(section.descriptionRes),
                            icon = section.icon, modifier = Modifier.weight(1f).fillMaxHeight(), onClick = { onSelect(section) })
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
internal fun SettingsSearchScreen(query: String, viewModel: SettingsViewModel, onBack: () -> Unit, onAbout: () -> Unit) {
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val entries = settingsCatalog(viewModel).filter { entry ->
        matchesSettingsQuery(query, resources.getString(entry.title),
            (listOfNotNull(entry.description) + entry.searchTerms).joinToString(" ", transform = resources::getString),
            resources.getString(entry.destination.titleRes) + " " + resources.getString(entry.group), locale)
    }
    val aboutMatches = matchesSettingsQuery(query, resources.getString(R.string.settings_about),
        resources.getString(R.string.settings_about_summary),
        resources.getString(R.string.settings_changelog), locale)
    SettingsPage(stringResource(R.string.settings_search), onBack) {
        if (aboutMatches) item("about") {
            SettingCard(stringResource(R.string.settings_about), description = stringResource(R.string.settings_changelog_description),
                icon = SettingsDestinations.ABOUT.icon, onClick = onAbout)
        }
        if (entries.isEmpty() && !aboutMatches) item("empty") { Text(stringResource(R.string.settings_no_results)) }
        groupedSettings(entries, includeCategory = true)
    }
}

@Composable
internal fun SettingsAboutScreen(
    viewModel: ReleaseViewModel?,
    onBack: () -> Unit,
    overviewContent: (LazyListScope.() -> Unit)? = null,
) {
    val state = viewModel?.history?.collectAsStateWithLifecycle()?.value ?: ReleaseHistoryState()
    LaunchedEffect(viewModel) { viewModel?.loadHistory() }
    SettingsAboutPage(state, { viewModel?.loadHistory(retry = true) }, onBack, overviewContent)
}

@Composable
internal fun SettingsAboutPage(
    state: ReleaseHistoryState,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    overviewContent: (LazyListScope.() -> Unit)? = null,
) {
    var selected by remember { mutableStateOf<GitHubRelease?>(null) }
    val aboutContent: LazyListScope.() -> Unit = {
        item("about-summary") { AboutSummary(state.latestPublicationTime) }
        releaseNotes(state, onRetry) { selected = it }
    }
    if (overviewContent == null) {
        SettingsPage(stringResource(R.string.settings_about), onBack, content = aboutContent)
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = SettingsContentWidth).fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                overviewContent()
                aboutContent()
            }
        }
    }
    selected?.let { ReleaseDialog(ReleaseDialogRequest(ReleaseDialogMode.WhatsNew, it), { selected = null }) }
}

/** Who helped with the app, and with what. */
private val Thanks = listOf("Elif B." to R.string.settings_thanks_elif)

@Composable
private fun AboutSummary(latestPublicationTime: Instant?) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val appInfo = remember(context) { getVersionAndInfo(context) }
    Column(
        modifier = Modifier
            .fillMaxWidth(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        ColoredAppText()
        Spacer(modifier = Modifier.height(24.dp))
        // App Version & GitHub
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.secondaryContainer,
                    RoundedCornerShape(20.dp)
                )
                .clip(shape = RoundedCornerShape(20.dp))
                .clickable { runCatching { uriHandler.openUri(ReleaseConfig.PROJECT_URL) } }
                .padding(15.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(
                    R.string.settings_version,
                    appInfo.versionName
                )
            )
            latestPublicationTime?.let {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.settings_updated, releaseDateLabel(it)),
                    color = MaterialTheme.colorScheme.secondary,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.settings_github),
                color = MaterialTheme.colorScheme.secondary
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.primaryContainer,
                    RoundedCornerShape(20.dp)
                )
                .clip(shape = RoundedCornerShape(20.dp))
                .animatedCreatorCard()
                .clickable { Toast.makeText(context, "💖", Toast.LENGTH_SHORT).show() }
                .padding(25.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.settings_made_by),
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.settings_for_you),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.secondaryContainer,
                    RoundedCornerShape(20.dp)
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val quiet = MaterialTheme.colorScheme.secondary
            Text(stringResource(R.string.settings_thanks), color = quiet, style = MaterialTheme.typography.labelSmall)
            for ((name, reason) in Thanks) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(name, style = MaterialTheme.typography.labelLarge)
                Text(stringResource(reason), color = quiet, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
