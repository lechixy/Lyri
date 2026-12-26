package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.R
import com.lechixy.lyri.data.lyrics.LyricsOrigin
import com.lechixy.lyri.data.lyrics.LyricsTiming
import com.lechixy.lyri.screens.settings.MUSICBRAINZ_URL

/** The end of the lyrics: who wrote them, once known, where they come from and how they are timed. It rises into place as it comes into view. */
@Composable
internal fun LyricsCredits(writers: List<String>?, origin: LyricsOrigin, timing: LyricsTiming, accent: Color, motion: Boolean, modifier: Modifier = Modifier, translated: Boolean = false) {
    val content = LocalContentColor.current
    val shape = RoundedCornerShape(22.dp)
    val shown = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(520)) }
    Column(
        modifier.graphicsLayer {
            alpha = shown.value
            translationY = (1 - shown.value) * 18.dp.toPx()
        }.widthIn(max = 420.dp).width(IntrinsicSize.Max).clip(shape).background(content.copy(alpha = 0.07f)).border(1.dp, content.copy(alpha = 0.08f), shape).padding(6.dp),
    ) {
        // Who wrote a song is looked up on its own, so it may come later than the lyrics.
        AnimatedVisibility(!writers.isNullOrEmpty(), enter = fadeIn(tween(if (motion) 320 else 0)) + expandVertically(tween(if (motion) 320 else 0))) {
            val names = remember { writers.orEmpty() }.let { writers ?: it }
            Credit(R.drawable.ic_nav_lyrics, stringResource(R.string.lyrics_writers), names.joinToString(), accent, origin.page?.takeIf { origin.writers.isNotEmpty() } ?: MUSICBRAINZ_URL)
        }
        if (origin.own) Credit(R.drawable.ic_person, stringResource(R.string.lyrics_source), stringResource(R.string.lyrics_own_source), accent, null, timing)
        else Credit(origin.provider.icon, stringResource(R.string.lyrics_source), origin.provider.label, accent, origin.page ?: origin.provider.url, timing)
        // Its terms ask for the name wherever a translation is shown.
        if (translated) Credit(R.drawable.ic_translate, stringResource(R.string.lyrics_translation), "Google Translate", accent, "https://translate.google.com")
        origin.sharedBy?.let { Credit(R.drawable.ic_person, stringResource(R.string.lyrics_shared_by), it, accent, origin.sharerPage ?: origin.provider.url) }
    }
}

/** One thanks: what for, and to whom. A tap opens the [url] it is known from, if there is one. */
@Composable
private fun Credit(icon: Int, label: String, value: String, accent: Color, url: String?, timing: LyricsTiming? = null) {
    val links = LocalUriHandler.current
    val content = LocalContentColor.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).then(if (url == null) Modifier else Modifier.clickable { runCatching { links.openUri(url) } }).padding(10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(accent.copy(alpha = 0.18f), CircleShape), Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(20.dp), accent) }
        Column(Modifier.weight(1f)) {
            Text(label, color = content.copy(alpha = 0.62f), style = lyricTextStyle(13.sp, 560).copy(letterSpacing = 0.em))
            Text(value, color = content, style = lyricTextStyle(17.sp, 680).copy(letterSpacing = 0.em, lineHeight = 1.3.em))
            if (timing != null) TimingLabel(timing, accent, lyricTextStyle(13.sp, 620).copy(letterSpacing = 0.em), Modifier.padding(top = 3.dp))
        }
        if (url != null) Icon(painterResource(R.drawable.ic_arrow_forward), null, Modifier.size(18.dp), content.copy(alpha = 0.4f))
    }
}
