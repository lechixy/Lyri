package com.lechixy.lyri.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lechixy.lyri.R
import com.lechixy.lyri.components.AppLoadingIndicator
import com.lechixy.lyri.components.settings.SettingCard
import com.lechixy.lyri.data.releases.GitHubRelease
import com.lechixy.lyri.data.releases.ReleaseConfig

/** Who helped with the app, and with what. */
private val Thanks = listOf("Elif B." to R.string.settings_thanks_elif)

internal fun LazyListScope.thanks() {
    item("thanks-header") { AboutHeading(R.string.settings_thanks, R.drawable.ic_heart_filled) }
    items(Thanks, key = { (name) -> "thanks:$name" }) { (name, reason) -> SettingCard(title = name, description = stringResource(reason)) }
}

@Composable
private fun AboutHeading(title: Int, icon: Int) = Row(
    Modifier.heightIn(min = 48.dp).padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Icon(painterResource(icon), null, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
    Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

internal fun LazyListScope.releaseNotes(state: ReleaseHistoryState, onRetry: () -> Unit, onSelect: (GitHubRelease) -> Unit) {
    item("releases-header") {
        AboutHeading(R.string.settings_changelog, R.drawable.ic_history)
    }
    if (state.loading) item("releases-loading") { AppLoadingIndicator(Modifier.padding(16.dp)) }
    if (state.failed) item("releases-error") {
        Column {
            Text(stringResource(R.string.changelog_failed))
            TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
        }
    }
    if (state.loaded && state.releases.isEmpty()) item("releases-empty") { Text(stringResource(R.string.changelog_empty)) }
    items(state.releases, key = { "release:${it.tagName}" }) { release ->
        SettingCard(title = release.name?.takeIf { it.isNotBlank() } ?: release.tagName,
            description = release.body.orEmpty().lineSequence().firstOrNull { it.isNotBlank() }
                ?.trim()?.trimStart('#', '*', ' ')?.take(160),
            onClick = { onSelect(release) })
    }
    item("releases-github") {
        val uri = LocalUriHandler.current
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            FilledTonalButton(onClick = { runCatching { uri.openUri(ReleaseConfig.RELEASES_URL) } }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_github), null)
                    Text(stringResource(R.string.github_label))
                }
            }
        }
    }
}
