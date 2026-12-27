package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.R
import com.lechixy.lyri.data.translate.LanguageDownload
import java.util.Locale
import kotlinx.coroutines.delay

/** The languages that a translation waits for; null while there are none. */
val LocalLanguageDownload = compositionLocalOf<LanguageDownload?> { null }

/** Lets those that wait for Wi-Fi be downloaded over mobile data. */
val LocalDownloadOverMobile = staticCompositionLocalOf<() -> Unit> { {} }

/** About how much one language is. */
internal const val LANGUAGE_MB = 30

/** How long the page says that there is no Wi-Fi, which may stay so for days. */
private const val WAITING_NOTICE_MS = 10_000L

/** Says which languages are being downloaded for the translation, for as long as they are. */
@Composable
fun LanguageDownloadLine(accent: Color, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    val download = LocalLanguageDownload.current
    var last by remember { mutableStateOf(download) }
    if (download != null && download != last) last = download
    AnimatedVisibility(download != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        last?.let { DownloadRow(it, accent, modifier, style) }
    }
}

/** The same as a pill over the lyrics. */
@Composable
internal fun LanguageDownloadNotice(accent: Color, motion: Boolean, modifier: Modifier = Modifier) {
    val download = LocalLanguageDownload.current
    var last by remember { mutableStateOf(download) }
    if (download != null && download != last) last = download
    var told by remember(download) { mutableStateOf(false) }
    LaunchedEffect(download) {
        if (download?.waiting != true) return@LaunchedEffect
        delay(WAITING_NOTICE_MS)
        told = true
    }
    val shape = RoundedCornerShape(18.dp)
    AnimatedVisibility(
        download != null && !told, modifier,
        enter = fadeIn(tween(240)) + if (motion) expandVertically(tween(320)) else EnterTransition.None,
        exit = fadeOut(tween(320)) + if (motion) shrinkVertically(tween(320)) else ExitTransition.None,
        label = "language download",
    ) {
        last?.let {
            DownloadRow(
                it, accent,
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).border(1.dp, accent.copy(alpha = 0.28f), shape)
                    .background(mixOklab(Night, accent, 0.2f).copy(alpha = 0.94f), shape).padding(horizontal = 12.dp, vertical = 7.dp),
                lyricTextStyle(13.sp, 600).copy(color = tinted(accent)),
            )
        }
    }
}

/** The names of [languages], given as two letters, for a reader of [locale]. */
internal fun languageNames(languages: Set<String>, locale: Locale): String =
    languages.map { Locale.forLanguageTag(it).getDisplayLanguage(locale).replaceFirstChar { letter -> letter.titlecase(locale) } }.sorted().joinToString()

@Composable
private fun DownloadRow(download: LanguageDownload, accent: Color, modifier: Modifier, style: TextStyle) {
    val locale = LocalConfiguration.current.locales[0]
    val names = remember(download.languages, locale) { languageNames(download.languages, locale) }
    Column(modifier) {
        Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (download.waiting) Icon(painterResource(R.drawable.ic_language), null, Modifier.size(16.dp), accent)
            else CircularProgressIndicator(Modifier.size(14.dp), accent, strokeWidth = 2.dp)
            Text(stringResource(if (!download.waiting) R.string.translate_downloading else if (download.mobile) R.string.translate_waiting else R.string.translate_offline, names), style = style)
        }
        if (download.waiting && download.mobile) Text(
            stringResource(R.string.translate_over_mobile, LANGUAGE_MB * download.languages.size),
            Modifier.padding(top = 8.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.22f)).clickable(role = Role.Button, onClick = LocalDownloadOverMobile.current)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            accent, style = style.copy(fontWeight = FontWeight.W600),
        )
    }
}
