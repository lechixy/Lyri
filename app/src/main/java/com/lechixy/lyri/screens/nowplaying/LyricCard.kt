package com.lechixy.lyri.screens.nowplaying

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.core.graphics.withSave
import com.lechixy.lyri.R
import com.lechixy.lyri.components.AppLoadingIndicator
import com.lechixy.lyri.components.DialogSurface
import com.lechixy.lyri.components.PredictiveDialog
import com.lechixy.lyri.components.settings.PercentSlider
import com.lechixy.lyri.screens.nowplaying.motion.MotionSheet
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionSheet
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A card while it is designed: its look, the chosen word, and the effects that play before they stand still. */
@Stable
internal class CardStudio(val content: LyricCardContent, private val scope: CoroutineScope, private val motion: Boolean) {
    val voices = cardVoices(content)
    var design by mutableStateOf(CardDesign())
    var chosen by mutableStateOf<CardWord?>(null)
    /** The words in their places, and those of the shape before while they fade. */
    var laid by mutableStateOf<LaidCard?>(null)
        private set
    var leaving by mutableStateOf<LaidCard?>(null)
        private set
    val arrived = Animatable(1f)
    private val playing = mutableStateMapOf<WordId, Float>()
    private val plays = HashMap<WordId, Job>()

    /** Where in its effect [word] stands still. */
    fun rest(word: CardWord): Float = design.of(word).at ?: laid?.best?.get(word.id) ?: 0.5f
    fun moment(word: CardWord): Float = playing[word.id] ?: rest(word)

    fun change(word: CardWord, change: (WordStyle) -> WordStyle) {
        design = design.copy(words = design.words + (word.id to change(design.of(word))))
    }

    /** Stops [word] at [at]; null for where its effect looks best. */
    fun hold(word: CardWord, at: Float?) {
        plays.remove(word.id)?.cancel()
        playing.remove(word.id)
        change(word) { it.copy(at = at?.coerceIn(0f, 1f)) }
    }

    /** Plays the effect of [word] until the moment it stands still in; first once [through] if wanted. */
    fun play(word: CardWord, through: Boolean = false, waitMs: Long = 0) {
        if (!motion || design.of(word).look != WordLook.Effect) return
        plays.remove(word.id)?.cancel()
        playing[word.id] = 0f
        plays[word.id] = scope.launch {
            delay(waitMs)
            if (through) {
                animate(0f, 1f, animationSpec = tween(1_150, easing = LinearEasing)) { at, _ -> playing[word.id] = at }
                delay(120)
            }
            animate(0f, rest(word), animationSpec = tween(900, easing = LinearOutSlowInEasing)) { at, _ -> playing[word.id] = at }
            playing.remove(word.id)
            plays.remove(word.id)
        }
    }

    fun playAll() = voices.flatMap { it.words }.filter { design.of(it).look == WordLook.Effect }.forEachIndexed { index, word -> play(word, waitMs = index * 110L) }

    suspend fun layOut(frame: CardFrame, lit: Set<WordId>, sheet: MotionSheet?) {
        val next = withContext(Dispatchers.Default) { layCard(content, voices, frame, lit, sheet) }
        val before = laid
        val moved = before != null && before.frame.copy(size = frame.size) != frame
        if (moved && motion) {
            arrived.snapTo(0f)
            leaving = before
        }
        laid = next
        if (moved && motion) arrived.animateTo(1f, tween(380, easing = LinearEasing))
        leaving = null
    }
}

/** A studio for the card: the whole window on a phone, a dialog on larger ones. Hands the picture to an app that the user picks. */
@Composable
internal fun LyricCardDialog(content: LyricCardContent, onDismiss: () -> Unit) {
    PredictiveDialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
            val wide = maxWidth > maxHeight || maxWidth >= 720.dp
            if (maxWidth < 600.dp || maxHeight < 480.dp) Surface(Modifier.fillMaxSize()) { CardStudioContent(content, wide, onDismiss, Modifier.safeDrawingPadding()) }
            else {
                Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss))
                // Of one size whatever the card's shape, so that only the card itself changes.
                DialogSurface(Modifier.safeDrawingPadding().padding(24.dp).widthIn(max = if (wide) 940.dp else 560.dp).heightIn(max = if (wide) 660.dp else 900.dp).fillMaxSize()) {
                    CardStudioContent(content, wide, onDismiss)
                }
            }
        }
    }
}

@Composable
internal fun CardStudioContent(content: LyricCardContent, wide: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val motion = rememberMotionAllowed(particles = true)
    val studio = remember(content) { CardStudio(content, scope, motion) }
    val sheet = rememberMotionSheet()
    val cover by produceState<CardCover?>(null, content) { value = content.cover?.let { withContext(Dispatchers.Default) { CardCover(it) } } }
    var sharing by remember { mutableStateOf(false) }
    val lit = remember(studio.design) { litWords(studio.voices, studio.design) }
    LaunchedEffect(studio, studio.design.frame, lit, sheet) { if (sheet != null) studio.layOut(studio.design.frame, lit, sheet) }
    // The effects come to their moments before the user's eyes, which says that they can be moved.
    LaunchedEffect(studio, studio.laid != null) { if (studio.laid != null) studio.playAll() }

    val share = {
        sharing = true
        scope.launch {
            try {
                val design = studio.design
                context.shareCard(withContext(Dispatchers.Default) { lyricCard(content, design, sheet, cover) })
            } finally {
                sharing = false
            }
        }
        Unit
    }
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            IconButton(onClose) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_close)) }
            Text(stringResource(R.string.card_title), Modifier.weight(1f), style = lyricTextStyle(18.sp, 700), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Button(share, enabled = studio.laid != null && !sharing) { Text(stringResource(R.string.action_share)) }
        }
        val preview = @Composable { place: Modifier ->
            if (studio.laid == null) Box(place, Alignment.Center) { AppLoadingIndicator() } else CardPreview(studio, sheet, cover, motion, place)
        }
        if (wide) Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
            preview(Modifier.weight(1.15f).fillMaxHeight())
            CardControls(studio, cover != null, tabs = false, Modifier.weight(1f).fillMaxHeight())
        } else {
            preview(Modifier.weight(1f).fillMaxWidth())
            CardControls(studio, cover != null, tabs = true, Modifier.fillMaxWidth().height(268.dp))
        }
    }
}

/** Where the card stands in the room it has. */
private class CardPlace(room: Size, height: Float) {
    val scale = minOf(room.width / CARD_WIDTH, room.height / height)
    val origin = Offset((room.width - CARD_WIDTH * scale) / 2, (room.height - height * scale) / 2)
    fun onCard(point: Offset) = (point - origin) / scale
}

@Composable
private fun CardPreview(studio: CardStudio, sheet: MotionSheet?, cover: CardCover?, motion: Boolean, modifier: Modifier) {
    val painter = remember(studio, sheet, cover) { CardPainter(studio.content, cover, sheet) }
    val design = studio.design
    fun <T> spec(wanted: androidx.compose.animation.core.FiniteAnimationSpec<T>) = if (motion) wanted else snap()
    val height = animateFloatAsState(design.frame.shape.height.toFloat(), spec(spring(0.92f, 210f)), label = "height")
    val blurred = animateFloatAsState(if (design.ground == CardGround.Cover && cover != null) 1f else 0f, spec(tween(420)), label = "cover")
    val dark = animateFloatAsState(if (design.ground == CardGround.Dark) 1f else 0f, spec(tween(420)), label = "dark")
    val song = animateFloatAsState(if (design.frame.song) 1f else 0f, spec(tween(300)), label = "song")
    val marked = animateFloatAsState(if (studio.chosen != null) 1f else 0f, spec(tween(180)), label = "chosen")
    // Kept while its mark fades.
    var lastChosen by remember { mutableStateOf<WordId?>(null) }
    LaunchedEffect(studio.chosen) { studio.chosen?.let { lastChosen = it.id } }
    val mark = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.White.toArgb(); strokeWidth = 4f } }
    val outline = remember { Path() }
    val text = studio.content.lines.joinToString("\n") { it.line.text }
    val words = studio.voices.flatMap { it.words }
    Canvas(
        modifier.testTag("card").semantics {
            contentDescription = text
            customActions = words.map { word -> CustomAccessibilityAction(word.text) { studio.chosen = word; true } }
        }.pointerInput(studio) {
            fun wordAt(point: Offset) = studio.laid?.at(CardPlace(size.toSize(), height.value).onCard(point))
            detectTapGestures(
                onLongPress = { point ->
                    wordAt(point)?.let { word ->
                        studio.chosen = word
                        studio.play(word, through = true)
                    }
                },
                onTap = { point -> studio.chosen = wordAt(point)?.takeIf { it.id != studio.chosen?.id } },
            )
        }.pointerInput(studio) {
            var at = 0f
            detectHorizontalDragGestures(onDragStart = { studio.chosen?.let { at = studio.moment(it) } }) { change, by ->
                val word = studio.chosen?.takeIf { studio.design.of(it).look == WordLook.Effect } ?: return@detectHorizontalDragGestures
                change.consume()
                at = (at + by / (size.width * 0.8f)).coerceIn(0f, 1f)
                studio.hold(word, at)
            }
        },
    ) {
        val laid = studio.laid ?: return@Canvas
        val tall = height.value
        val place = CardPlace(size, tall)
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.withSave {
                translate(place.origin.x, place.origin.y)
                scale(place.scale, place.scale)
                outline.rewind()
                val round = 16.dp.toPx() / place.scale
                outline.addRoundRect(RectF(0f, 0f, CARD_WIDTH.toFloat(), tall), round, round, Path.Direction.CW)
                clipPath(outline)
                painter.ground(this, tall, blurred.value, dark.value)
                fun words(card: LaidCard, shown: Float) {
                    if (shown <= 0.004f) return
                    val saved = if (shown < 1) saveLayerAlpha(0f, 0f, CARD_WIDTH.toFloat(), tall, (shown * 255).toInt()) else save()
                    // The words of another shape stay in its middle, and so in the middle of this one.
                    translate(0f, (tall - card.height) / 2)
                    val picked = lastChosen
                    if (picked != null && marked.value > 0) for (box in card.boxes(picked)) {
                        for (filled in listOf(true, false)) {
                            mark.style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
                            mark.alpha = (marked.value * if (filled) 38 else 170).toInt()
                            drawRoundRect(box.left - 14f, box.top + 2f, box.right + 14f, box.bottom - 2f, 22f, 22f, mark)
                        }
                    }
                    painter.words(this, card, studio.design::of, studio::moment)
                    restoreToCount(saved)
                }
                val before = studio.leaving
                if (before == null) words(laid, 1f) else {
                    // One is nearly gone when the other comes, or the same words would show twice.
                    words(before, (1 - studio.arrived.value / 0.45f).coerceIn(0f, 1f))
                    words(laid, ((studio.arrived.value - 0.3f) / 0.7f).coerceIn(0f, 1f))
                }
                painter.song(this, tall, song.value)
            }
        }
    }
}

private enum class CardTab(val label: Int) { Shape(R.string.card_shape), Ground(R.string.card_ground), Words(R.string.card_words), Text(R.string.card_text) }

@Composable
private fun CardControls(studio: CardStudio, cover: Boolean, tabs: Boolean, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    var tab by remember { mutableStateOf(CardTab.Shape) }
    AnimatedContent(
        studio.chosen, modifier, contentKey = { it?.id }, label = "controls",
        transitionSpec = { ((fadeIn(tween(220, 60)) + slideInVertically(tween(260)) { it / 14 }) togetherWith fadeOut(tween(110))).using(null) },
    ) { word ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            if (word != null) WordControls(studio, word, accent)
            else {
                CardTips(accent)
                if (tabs) {
                    Choices { CardTab.entries.forEach { Choice(stringResource(it.label), it == tab, accent) { tab = it } } }
                    AnimatedContent(tab, label = "tab", transitionSpec = { (fadeIn(tween(180, 50)) togetherWith fadeOut(tween(90))).using(null) }) { shown ->
                        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { CardSection(studio, shown, cover, accent) }
                    }
                } else for (section in CardTab.entries) {
                    BubbleTitle(section.label)
                    CardSection(studio, section, cover, accent)
                }
            }
        }
    }
}

/** What can be done, one thing at a time. */
@Composable
private fun CardTips(accent: Color) {
    val tips = listOf(R.string.card_tip_tap, R.string.card_tip_drag, R.string.card_tip_hold, R.string.card_tip_plain)
    var tip by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_200)
            tip = (tip + 1) % tips.size
        }
    }
    Row(
        Modifier.fillMaxWidth().height(56.dp).background(accent.copy(alpha = 0.12f), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_wand_stars), null, Modifier.size(20.dp), accent)
        AnimatedContent(
            tip, Modifier.weight(1f), label = "tip", contentAlignment = Alignment.CenterStart,
            transitionSpec = { ((fadeIn(tween(320, 120)) + slideInVertically(tween(420)) { it / 3 }) togetherWith (fadeOut(tween(180)) + slideOutVertically(tween(260)) { -it / 3 })).using(null) },
        ) { Text(stringResource(tips[it]), style = lyricTextStyle(13.sp, 560).copy(letterSpacing = 0.em, lineHeight = 1.3.em), maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun CardSection(studio: CardStudio, section: CardTab, cover: Boolean, accent: Color) {
    val design = studio.design
    fun frame(change: CardFrame) { studio.design = studio.design.copy(frame = change) }
    val label = lyricTextStyle(13.sp, 600)
    when (section) {
        CardTab.Shape -> Choices {
            for ((shape, name, icon) in listOf(
                Triple(CardShape.Square, R.string.card_square, R.drawable.ic_frame_square),
                Triple(CardShape.Portrait, R.string.card_portrait, R.drawable.ic_frame_portrait),
                Triple(CardShape.Tall, R.string.card_tall, R.drawable.ic_frame_tall),
            )) Choice(stringResource(name), design.frame.shape == shape, accent, icon = icon) { frame(design.frame.copy(shape = shape)) }
        }
        CardTab.Ground -> {
            Choices {
                Choice(stringResource(R.string.card_ground_album), design.ground == CardGround.Album, accent, icon = R.drawable.ic_backdrop_album) { studio.design = design.copy(ground = CardGround.Album) }
                if (cover) Choice(stringResource(R.string.card_ground_cover), design.ground == CardGround.Cover, accent, icon = R.drawable.ic_cover) { studio.design = design.copy(ground = CardGround.Cover) }
                Choice(stringResource(R.string.card_ground_dark), design.ground == CardGround.Dark, accent, icon = R.drawable.ic_backdrop_amoled) { studio.design = design.copy(ground = CardGround.Dark) }
            }
            SwitchRow(stringResource(R.string.card_song), design.frame.song) { frame(design.frame.copy(song = it)) }
        }
        CardTab.Words -> {
            Choices {
                for ((look, name, icon) in listOf(
                    Triple(WordLook.Effect, R.string.card_word_effect, R.drawable.ic_wand_stars),
                    Triple(WordLook.Color, R.string.card_word_color, R.drawable.ic_palette),
                    Triple(WordLook.Plain, R.string.card_word_plain, R.drawable.ic_text_size),
                )) Choice(stringResource(name), design.look == look, accent, icon = icon) {
                    // A choice for all of them goes for those that had one of their own, too.
                    studio.design = design.copy(look = look, words = emptyMap())
                    studio.playAll()
                }
            }
            if (design.words.isNotEmpty()) TextButton({ studio.design = design.copy(words = emptyMap()) }) { Text(stringResource(R.string.card_reset)) }
        }
        CardTab.Text -> {
            Choices {
                for ((side, name, icon) in listOf(
                    Triple(CardSide.Start, R.string.card_side_start, R.drawable.ic_align_start),
                    Triple(CardSide.Middle, R.string.card_side_middle, R.drawable.ic_align_middle),
                    Triple(CardSide.End, R.string.card_side_end, R.drawable.ic_align_end),
                )) Choice(stringResource(name), design.frame.side == side, accent, icon = icon) { frame(design.frame.copy(side = side)) }
            }
            if (studio.content.hasTranslation) SwitchRow(stringResource(R.string.card_translation), design.frame.translation) { frame(design.frame.copy(translation = it)) }
            PercentSlider(stringResource(R.string.settings_text_size), Math.round(design.frame.size * 100), 50..100, { frame(studio.design.frame.copy(size = it / 100f)) }, true, accent, LocalContentColor.current, label, Modifier.padding(horizontal = 8.dp))
        }
    }
}

@Composable
internal fun SwitchRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).selectable(on, role = Role.Switch) { onChange(!on) }.padding(horizontal = 8.dp),
    Arrangement.SpaceBetween, Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f), style = lyricTextStyle(13.sp, 600))
    Switch(on, null, Modifier.padding(vertical = 6.dp))
}

@Composable
private fun WordControls(studio: CardStudio, word: CardWord, accent: Color) {
    val style = studio.design.of(word)
    val effect = style.look == WordLook.Effect
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("\u201C${word.text}\u201D", Modifier.weight(1f).padding(start = 8.dp), style = lyricTextStyle(18.sp, 700), maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton({ studio.play(word, through = true) }, enabled = effect) { Icon(painterResource(R.drawable.ic_play), stringResource(R.string.card_play)) }
        IconButton({ studio.chosen = null }) { Icon(painterResource(R.drawable.ic_check), stringResource(R.string.card_done), tint = accent) }
    }
    Choices {
        for ((look, name) in listOf(WordLook.Effect to R.string.card_word_effect, WordLook.Color to R.string.card_word_color, WordLook.Plain to R.string.card_word_plain)) {
            Choice(stringResource(name), style.look == look, accent, look != WordLook.Effect || word.moves) {
                studio.change(word) { it.copy(look = look) }
                studio.play(word)
            }
        }
    }
    AnimatedVisibility(effect) {
        Column(Modifier.padding(horizontal = 8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(R.string.card_moment), style = lyricTextStyle(13.sp, 600))
                TextButton({ studio.hold(word, null); studio.play(word) }, enabled = style.at != null) { Text(stringResource(R.string.card_best_moment)) }
            }
            val name = stringResource(R.string.card_moment)
            Slider(studio.moment(word), { studio.hold(word, it) }, Modifier.height(36.dp).testTag("moment").semantics { contentDescription = name })
        }
    }
    AnimatedVisibility(style.look != WordLook.Plain) {
        val own = word.cue?.let { studio.content.themes[it.theme]?.palette() }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(stringResource(R.string.card_word_color), Modifier.weight(1f), style = lyricTextStyle(13.sp, 600))
            val album = studio.content.album
            Dot(own?.let { listOf(it.start, it.middle, it.end) } ?: listOf(Color.White, album.primary), style.tint == null, stringResource(R.string.card_own_color)) { studio.change(word) { it.copy(tint = null) } }
            album.tints().forEachIndexed { index, color -> Dot(listOf(color, color), style.tint == index, "${index + 1}") { studio.change(word) { it.copy(tint = index) } } }
        }
    }
}

@Composable
private fun Dot(colors: List<Color>, chosen: Boolean, name: String, onChoose: () -> Unit) {
    val ring = LocalContentColor.current
    val inset by animateFloatAsState(if (chosen) 5f else 1f, label = "inset")
    Box(
        Modifier.size(34.dp).clip(CircleShape).selectable(chosen, role = Role.RadioButton, onClick = onChoose).semantics { contentDescription = name }
            .border(if (chosen) 2.dp else 1.dp, ring.copy(alpha = if (chosen) 0.9f else 0.2f), CircleShape).padding(inset.dp).background(Brush.linearGradient(colors), CircleShape),
    )
}

private suspend fun Context.shareCard(card: Bitmap) {
    try {
        val file = withContext(Dispatchers.IO) {
            File(cacheDir, "cards").apply { mkdirs() }.resolve("lyri.png").also { file -> file.outputStream().use { card.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The system's sheet shows the picture it finds here.
        send.clipData = ClipData.newRawUri(null, uri)
        startActivity(Intent.createChooser(send, null))
    } catch (_: IOException) {
        Toast.makeText(this, R.string.card_failed, Toast.LENGTH_SHORT).show()
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.card_failed, Toast.LENGTH_SHORT).show()
    }
}
