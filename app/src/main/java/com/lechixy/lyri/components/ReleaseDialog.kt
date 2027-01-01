package com.lechixy.lyri.components

import android.text.method.LinkMovementMethod
import android.text.format.Formatter
import android.text.util.Linkify
import android.widget.TextView
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.lechixy.lyri.BuildConfig
import com.lechixy.lyri.R
import com.lechixy.lyri.data.releases.ReleaseConfig
import com.lechixy.lyri.data.releases.ReleaseDialogMode
import com.lechixy.lyri.data.releases.ReleaseDialogRequest
import com.lechixy.lyri.data.releases.UpdateFailure
import com.lechixy.lyri.data.releases.UpdateState
import com.lechixy.lyri.data.releases.normalizeVersion
import com.lechixy.lyri.util.FormatUtils
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.linkify.LinkifyPlugin
import kotlinx.coroutines.delay
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle


@Composable
fun ReleaseDialog(
    request: ReleaseDialogRequest,
    onDismiss: () -> Unit,
    updateState: UpdateState = UpdateState.Idle,
    /** Of the download, in bytes. */
    updateSize: Long? = null,
    /** Installs the update; without it the release is opened on GitHub. */
    onUpdate: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val release = request.release
    val update = request.mode == ReleaseDialogMode.UpdateAvailable
    fun open(url: String) {
        if (url.toHttpUrlOrNull()?.isHttps == true) uriHandler.openUri(url)
    }

    val date = release.publicationTime?.let { releaseDateLabel(it) }
    PredictiveAlertDialog(
        onDismissRequest = onDismiss,
        // A touch beside the dialog should not end a download.
        dismissible = !updateState.busy,
        title = { Text(release.name?.takeIf { it.isNotBlank() } ?: release.tagName, maxLines = 3) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    date?.let { label ->
                        Surface(
                            shape = AssistChipDefaults.shape,
                            color = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = AssistChipDefaults.assistChipBorder(enabled = true),
                        ) {
                            Row(
                                modifier = Modifier.height(AssistChipDefaults.Height).padding(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_calendar),
                                    contentDescription = null,
                                    modifier = Modifier.size(AssistChipDefaults.IconSize),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    AssistChip(
                        onClick = {},
                        label = {
                            Text(
                                if (update) stringResource(R.string.release_update_available) else stringResource(
                                    R.string.release_whats_new
                                ),
                                maxLines = 1,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_wand_stars),
                                contentDescription = null,
                                modifier = Modifier.size(AssistChipDefaults.IconSize),
                            )
                        }
                    )
                    if (update) {
                        SuggestionChip(onClick = {}, label = {
                            Text(
                                "v${normalizeVersion(BuildConfig.VERSION_NAME)} → v${
                                    normalizeVersion(
                                        release.tagName
                                    )
                                }",
                                maxLines = 1,
                            )
                        })
                    }
                    AssistChip(
                        onClick = { open(release.htmlUrl) },
                        label = { Text(stringResource(R.string.github_label), maxLines = 1) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_github),
                                contentDescription = null,
                                modifier = Modifier.size(AssistChipDefaults.IconSize),
                            )
                        })
                }

                val body = release.body?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.release_no_notes)
                val foreground = MaterialTheme.colorScheme.onSurface.toArgb()
                val accent = MaterialTheme.colorScheme.primary.toArgb()
                val markwon = remember(context, uriHandler) {
                    Markwon.builder(context)
                        .usePlugin(LinkifyPlugin.create(Linkify.WEB_URLS))
                        .usePlugin(object : AbstractMarkwonPlugin() {
                            override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
                                builder.linkResolver { _, link -> link.toHttpUrlOrNull()?.let { uriHandler.openUri(it.toString()) } }
                            }
                        })
                        .build()
                }
                val notes = remember(markwon, body) { markwon.toMarkdown(body) }
                AndroidView(modifier = Modifier.fillMaxWidth(), factory = {
                    TextView(it).apply {
                        textSize = 14f; setLineSpacing(0f, 1.15f); setHorizontallyScrolling(false)
                        movementMethod = LinkMovementMethod.getInstance()
                    }
                }, update = {
                    it.setTextColor(foreground); it.setLinkTextColor(accent)
                    markwon.setParsedMarkdown(it, notes)
                })
            }
            if (update && onUpdate != null) UpdateStatus(updateState, updateSize)
        } }, confirmButton = {
            val incompatible = updateState == UpdateState.Failed(UpdateFailure.Incompatible)
            if (update && onUpdate != null && !incompatible) {
                if (!updateState.busy) TextButton(onClick = onUpdate) {
                    Text(stringResource(when (updateState) {
                        UpdateState.NeedsPermission -> R.string.release_update_allow
                        is UpdateState.Failed -> R.string.action_retry
                        else -> R.string.release_update
                    }))
                }
            } else TextButton(onClick = {
                if (update) open(ReleaseConfig.STORE_URL.ifBlank { release.htmlUrl })
                onDismiss()
            }) {
                Text(stringResource(when {
                    incompatible -> R.string.release_open_github
                    update -> R.string.release_update
                    else -> android.R.string.ok
                }))
            }
        }, dismissButton = {
            if (update) TextButton(onClick = onDismiss) {
                Text(stringResource(if (updateState is UpdateState.Downloading) android.R.string.cancel else R.string.release_later))
            }
        })
}

/** What tapping "Update" does, how far it is, or why it did not work. */
@Composable
private fun UpdateStatus(state: UpdateState, size: Long?) {
    val context = LocalContext.current
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val text = when (state) {
        UpdateState.Idle -> stringResource(R.string.release_update_hint, Formatter.formatShortFileSize(context, size ?: 0))
        UpdateState.NeedsPermission -> stringResource(R.string.release_update_permission)
        is UpdateState.Downloading -> stringResource(R.string.release_update_downloading, state.percent)
        UpdateState.Installing, is UpdateState.Confirm -> stringResource(R.string.release_update_installing)
        is UpdateState.Failed -> stringResource(when (state.reason) {
            UpdateFailure.Download -> R.string.release_update_failed_download
            UpdateFailure.Space -> R.string.release_update_failed_space
            UpdateFailure.Incompatible -> R.string.release_update_failed_incompatible
            UpdateFailure.Install -> R.string.release_update_failed_install
        })
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (state) {
            is UpdateState.Downloading -> LinearProgressIndicator({ state.percent / 100f }, Modifier.fillMaxWidth(), trackColor = track)
            UpdateState.Installing, is UpdateState.Confirm -> LinearProgressIndicator(Modifier.fillMaxWidth(), trackColor = track)
            else -> Unit
        }
        Text(text, style = MaterialTheme.typography.bodySmall,
            color = if (state is UpdateState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun releaseDateLabel(publicationTime: Instant): String {
    val locale = LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    val date = remember(publicationTime, locale, zone) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(zone)
            .format(publicationTime)
    }
    val relativeTime by produceState(
        initialValue = FormatUtils.formatRelativeTime(publicationTime, locale),
        publicationTime,
        locale,
    ) {
        while (true) {
            value = FormatUtils.formatRelativeTime(publicationTime, locale)
            delay(60_000)
        }
    }
    return stringResource(R.string.release_publication_date, date, relativeTime)
}
