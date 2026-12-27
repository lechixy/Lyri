package com.lechixy.lyri.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lechixy.lyri.R
import com.lechixy.lyri.components.settings.SettingCard
import com.lechixy.lyri.data.releases.ReleaseConfig

/** Opens the project's page, where a star can be left. */
@Composable
private fun StarButton(onOpened: () -> Unit) {
    val uri = LocalUriHandler.current
    Button(onClick = {
        runCatching { uri.openUri(ReleaseConfig.PROJECT_URL) }
        onOpened()
    }) { Text(stringResource(R.string.star_give), maxLines = 1) }
}

/** The standing request on the About page. */
@Composable
internal fun StarCard(onOpened: () -> Unit) = SettingCard(
    title = stringResource(R.string.star_card_title),
    description = stringResource(R.string.star_card_text),
    icon = R.drawable.ic_star,
    action = { StarButton(onOpened) },
)

/** The request that comes up once. */
@Composable
internal fun StarDialog(onDismiss: () -> Unit) = PredictiveAlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(painterResource(R.drawable.ic_star), null, Modifier.size(32.dp), MaterialTheme.colorScheme.primary) },
    title = { Text(stringResource(R.string.star_dialog_title)) },
    text = { Text(stringResource(R.string.star_dialog_text)) },
    confirmButton = { StarButton(onDismiss) },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.star_close)) } },
)
