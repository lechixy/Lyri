package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.lyrics.LyricLine
import android.text.TextDirectionHeuristics
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.VocalLayer
import com.lechixy.lyri.screens.nowplaying.motion.LetterFlight
import com.lechixy.lyri.screens.nowplaying.motion.LetterPose
import com.lechixy.lyri.screens.nowplaying.motion.MotionSheet
import com.lechixy.lyri.screens.nowplaying.motion.SymbolPainter
import com.lechixy.lyri.screens.nowplaying.motion.SymbolShape
import com.lechixy.lyri.screens.nowplaying.motion.scatter
import com.lechixy.lyri.screens.nowplaying.motion.shardSeed
import com.lechixy.lyri.screens.nowplaying.sung.RunningBurst
import com.lechixy.lyri.screens.nowplaying.sung.SungColors
import com.lechixy.lyri.screens.nowplaying.sung.SungFrame
import com.lechixy.lyri.screens.nowplaying.sung.SungLayout
import com.lechixy.lyri.screens.nowplaying.sung.SungModel
import com.lechixy.lyri.screens.nowplaying.sung.SungPainter
import com.lechixy.lyri.screens.nowplaying.sung.SungType
import kotlin.math.abs
import kotlin.math.hypot

/*
 * The picture of a few lines: what it can look like, how its words are laid out, and how it is drawn, on the screen while
 * it is designed and into a bitmap to share. All measures are pixels of the shared picture.
 */

/** What a picture of a few lines shows. */
@Stable
internal class LyricCardContent(
    val lines: List<LyricRow.Line>,
    val themes: Map<String, ThemeStyle>,
    val title: String,
    val artist: String,
    val album: AlbumColors,
    val cover: ImageBitmap? = null,
    /** What lines mean, by their text. */
    val translated: Map<String, String> = emptyMap(),
) {
    val hasTranslation = lines.any { it.meaning(translated) != null }
}

internal const val CARD_WIDTH = 1080

internal enum class CardShape(val height: Int) { Square(1080), Portrait(1350), Tall(1920) }
internal enum class CardGround { Album, Cover, Dark }
internal enum class CardSide { Start, Middle, End }

/** A word stands still in the middle of its effect, only takes its colours, or looks like the others. */
internal enum class WordLook { Effect, Color, Plain }

/** The word that begins at [start] of the text of a [voice]. */
internal data class WordId(val voice: Int, val start: Int)

/** [at] is the share of its effect after which the word stands still, null for the best one; [tint] is one of the album's colours, null for its own. */
internal data class WordStyle(val look: WordLook, val at: Float? = null, val tint: Int? = null)

/** What decides where the words stand. [size] is a share of the largest text that fits. */
internal data class CardFrame(val shape: CardShape = CardShape.Square, val side: CardSide = CardSide.Start, val size: Float = 1f, val song: Boolean = true, val translation: Boolean = true)

/** [look] is that of every themed word that has no style of its own in [words]. */
internal data class CardDesign(
    val frame: CardFrame = CardFrame(),
    val ground: CardGround = CardGround.Album,
    val look: WordLook = WordLook.Effect,
    val words: Map<WordId, WordStyle> = emptyMap(),
) {
    fun of(word: CardWord): WordStyle {
        val style = words[word.id] ?: WordStyle(if (word.themed) look else WordLook.Plain)
        return if (style.look == WordLook.Effect && !word.moves) style.copy(look = WordLook.Color) else style
    }
}

/** A word that can be designed: a themed one with all that its [cue] covers, or any other. */
internal class CardWord(val id: WordId, val end: Int, val text: String, val cue: Cue?) {
    val themed get() = cue != null
    /** Some themes only have colours. */
    val moves get() = cue?.particles ?: true
}

private val anyWord = Regex("[\\p{L}\\p{M}\\p{N}]+(?:['’‘ʼ‐‑-][\\p{L}\\p{M}\\p{N}]+)*")

/** One voice of a line, and the words in it. */
internal class CardVoice(val layer: VocalLayer, val backing: Boolean, number: Int) {
    val words: List<CardWord> = run {
        val text = layer.line.text
        val themed = layer.cues.map { CardWord(WordId(number, it.start), it.end, text.substring(it.start, it.end), it) }
        val others = anyWord.findAll(text).filter { match -> layer.cues.none { match.range.first < it.end && match.range.last >= it.start } }
            .map { CardWord(WordId(number, it.range.first), it.range.last + 1, it.value, null) }
        (themed + others).sortedBy { it.id.start }
    }
}

internal fun cardVoices(content: LyricCardContent): List<CardVoice> = content.lines
    .flatMap { row -> listOfNotNull(row.lead?.let { it to false }, row.backing?.let { it to true }) }
    .mapIndexed { index, (layer, backing) -> CardVoice(layer, backing, index) }

/** The words without a theme that [design] gives colours or an effect; the line is cut around them. */
internal fun litWords(voices: List<CardVoice>, design: CardDesign): Set<WordId> =
    voices.flatMap { it.words }.filter { !it.themed && design.of(it).look != WordLook.Plain }.mapTo(HashSet()) { it.id }

private const val MARGIN = 84f
private const val COVER = 132f
private const val LARGEST = 116f
private const val SMALLEST = 34f
private const val SMALLEST_NOTE = 26f
/** The size of a translation as a share of its line's, and the room between them in em of the line. */
private const val NOTE_SHARE = 0.5f
private const val NOTE_GAP = 0.08f
/** The room between two lines, in em; more where meanings stand between them, so that each is seen with its own line. */
private const val LINE_GAP = 0.3f
private const val NOTED_LINE_GAP = 0.5f
/** How long an effect lasts here; everything in it goes by shares of this. */
internal const val CARD_BURST_MS = 700f
/** The picture is about three times as fine as a screen's own points. */
private val CardDensity = Density(2.6f)

/** The look of words without a theme: the album's colours and the effect of themes that have none of their own. */
private const val OWN = "card"

private fun ownStyle(album: AlbumColors): ThemeStyle {
    fun hex(color: Color) = "#%06X".format(java.util.Locale.ROOT, color.toArgb() and 0xFFFFFF)
    return ThemeStyle(listOf(hex(mixOklab(Color.White, album.primary, 0.3f)), hex(album.primary)), listOf("✦", "✧"), 1, letters = "breathe")
}

/** A voice in its place, [y] from the top, with what it means under it. [cues] are the words that its model's highlights belong to. */
internal class LaidVoice(val voice: CardVoice, val layout: SungLayout, val y: Float, val cues: List<CardWord>, val note: SungLayout? = null)

/** The words of a card in their places. [best] is where each word's effect looks best. */
internal class LaidCard(val frame: CardFrame, val lit: Set<WordId>, val voices: List<LaidVoice>, val best: Map<WordId, Float>) {
    val height = frame.shape.height.toFloat()

    /** The room each word takes, on every line it stands on. */
    fun boxes(id: WordId): List<Rect> = voices.firstOrNull { it.voice.words.any { word -> word.id == id } }?.let { laid ->
        val word = laid.voice.words.first { it.id == id }
        laid.layout.boxes(id.start, word.end).map { it.translate(MARGIN, laid.y) }
    }.orEmpty()

    /** The word at [point], with a little room around it for the finger. */
    fun at(point: Offset): CardWord? = voices.flatMap { it.voice.words }.map { word -> word to (boxes(word.id).minOfOrNull { it.distanceTo(point) } ?: Float.MAX_VALUE) }
        .filter { it.second < 26f }.minByOrNull { it.second }?.first
}

private fun rightToLeft(text: String) = TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(text, 0, text.length)

private fun Rect.distanceTo(point: Offset) = hypot(maxOf(left - point.x, 0f, point.x - right), maxOf(top - point.y, 0f, point.y - bottom))

/** Takes a moment; not for the main thread. */
internal fun layCard(content: LyricCardContent, voices: List<CardVoice>, frame: CardFrame, lit: Set<WordId>, sheet: MotionSheet?): LaidCard {
    val styles = content.themes + (OWN to ownStyle(content.album))
    val words = voices.map { voice -> voice.words.filter { it.themed || it.id in lit } }
    val models = voices.mapIndexed { index, voice ->
        val cues = words[index].map { it.cue ?: Cue(it.id.start, it.end, OWN, 0, 0, automatic = true, particles = true) }
        // Without the time of each word all of them are drawn as sung.
        SungModel(voice.layer.line.copy(words = null), cues, (voice.layer.effects + words[index].filter { !it.themed }.map { it.id.start until it.end }).sortedBy { it.first }, styles)
    }
    val tall = frame.shape == CardShape.Tall
    val height = frame.shape.height
    val top = if (tall) 220f else MARGIN
    val room = (if (frame.song) height - MARGIN - COVER - (if (tall) 160f else 64f) else height - top) - top
    val width = CARD_WIDTH - 2 * MARGIN
    fun type(size: Float, voice: CardVoice) = SungType(size, 720, -0.025f, 1.2f, atEnd = frame.side == CardSide.End, centred = frame.side == CardSide.Middle).let { if (voice.backing) it.backing() else it }
    fun layouts(size: Float) = models.mapIndexed { index, model -> SungLayout(model, type(size, voices[index]), width) }
    val notes = voices.map { voice -> voice.layer.line.text.let { text -> content.translated[text]?.takeIf { frame.translation }?.let { it to rightToLeft(text) } } }
    val gap = if (notes.any { it != null }) NOTED_LINE_GAP else LINE_GAP
    /** A meaning stands at the side of its line, also when only one of the two is written from the right. */
    fun notes(size: Float) = notes.mapIndexed { index, note ->
        note?.let { (text, mirrored) ->
            val line = type(size, voices[index])
            SungLayout(SungModel(LyricLine(text, 0, 0)), line.copy(sizePx = maxOf(SMALLEST_NOTE, line.sizePx * NOTE_SHARE), weight = 560, spacing = 0f, atEnd = line.atEnd != (mirrored != rightToLeft(text))), width)
        }
    }
    fun taken(laid: List<SungLayout>, under: List<SungLayout?>, size: Float) =
        laid.sumOf { it.height.toDouble() }.toFloat() + under.sumOf { note -> note?.let { it.height + NOTE_GAP * size }?.toDouble() ?: 0.0 }.toFloat() + gap * size * (laid.size - 1)
    fun breaksWords(size: Float) = voices.any { voice ->
        val paint = SungLayout.paint(type(size, voice))
        voice.layer.line.text.split(' ').any { paint.measureText(it) > width }
    }
    var size = LARGEST
    var laid = layouts(size)
    var under = notes(size)
    while (size > SMALLEST && (taken(laid, under, size) > room || breaksWords(size))) {
        size = maxOf(SMALLEST, size * 0.94f)
        laid = layouts(size)
        under = notes(size)
    }
    if (frame.size != 1f) {
        size *= frame.size
        laid = layouts(size)
        under = notes(size)
    }
    var y = top + maxOf(0f, (room - taken(laid, under, size)) / 2)
    val placed = laid.mapIndexed { index, layout -> LaidVoice(voices[index], layout, y, words[index], under[index]).also { y += layout.height + (it.note?.let { note -> note.height + NOTE_GAP * size } ?: 0f) + gap * size } }
    val best = if (sheet == null) emptyMap() else words.flatten().associate { word -> word.id to bestMoment(sheet, styles[word.cue?.theme ?: OWN], word.text) }
    return LaidCard(frame, lit, placed, best)
}

/**
 * The share of its effect at which a word in [style] looks best standing still: its symbols and its glow show, while its
 * letters are all there and close enough to their places to be read, without reaching into the words beside it.
 */
internal fun bestMoment(sheet: MotionSheet, style: ThemeStyle?, word: String): Float {
    if (style == null) return 0.5f
    val motion = sheet.motion(style.motion)
    val letters = sheet.letters(style.letters)?.let { flight -> List(word.length) { LetterFlight(flight, scatter(shardSeed(word), it, word.length)) } }.orEmpty()
    val pose = LetterPose()
    fun shown(shape: SymbolShape, ms: Float) = shape.animation?.let { it.opacityAt(it.progress(ms, CARD_BURST_MS), shape.opacity) } ?: shape.opacity
    fun worth(at: Float): Float {
        val ms = at * CARD_BURST_MS
        val shapes = listOfNotNull(motion.before, motion.after)
        val box = motion.box.animation?.let { it.opacityAt(it.progress(ms, CARD_BURST_MS), motion.box.opacity) } ?: motion.box.opacity
        val symbols = if (shapes.isEmpty()) 0f else box * shapes.map { shown(it, ms) }.average().toFloat()
        var moved = 0f
        for (letter in letters) if (letter.pose(ms, CARD_BURST_MS, letter.motion.extra, pose)) {
            val far = hypot(pose.x, pose.y)
            moved += 0.7f * pose.glow + 0.8f * minOf(far, 0.2f) + 0.4f * minOf(abs(pose.scaleX - 1), 0.3f) -
                1.8f * (1 - pose.alpha) - 2.2f * maxOf(0f, far - 0.28f) - 5f * maxOf(0f, abs(pose.x) - 0.05f) -
                0.02f * maxOf(0f, abs(pose.turn) - 18) - 0.12f * maxOf(0f, abs(pose.skew) - 1.5f)
        }
        // Letters on the move alone would look like a mistake: something of the symbols has to be there.
        val missing = if (shapes.isEmpty()) 0f else maxOf(0f, 0.45f - box * shapes.maxOf { shown(it, ms) })
        return symbols - 2.5f * missing + if (letters.isEmpty()) 0f else moved / letters.size
    }
    return (3..23).map { it / 25f }.maxBy(::worth)
}

/** The song's cover as the card needs it: one that any canvas can draw, and a blurred one for the ground. */
internal class CardCover(cover: ImageBitmap) {
    // A cover from the system may only be drawn by the graphics chip.
    val sharp: Bitmap = cover.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
    val blurred: Bitmap = blurred(sharp)

    private fun blurred(image: Bitmap): Bitmap {
        val side = 48
        val small = image.scale(side, side)
        var pixels = IntArray(side * side).also { small.getPixels(it, 0, side, 0, 0, side, side) }
        // A few box blurs one way and the other come close to a Gaussian one.
        repeat(3) { for (step in intArrayOf(1, side)) pixels = boxBlur(pixels, side, step) }
        return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
    }

    private fun boxBlur(pixels: IntArray, side: Int, step: Int) = IntArray(pixels.size) { index ->
        val along = if (step == 1) index % side else index / side
        var red = 0; var green = 0; var blue = 0
        for (offset in -4..4) {
            val pixel = pixels[index + ((along + offset).coerceIn(0, side - 1) - along) * step]
            red += pixel shr 16 and 255; green += pixel shr 8 and 255; blue += pixel and 255
        }
        (255 shl 24) or (red / 9 shl 16) or (green / 9 shl 8) or blue / 9
    }
}

/** Draws cards. It keeps what it prepared for the words, so one serves one card, on one thread. */
internal class CardPainter(private val content: LyricCardContent, private val cover: CardCover?, private val sheet: MotionSheet?) {
    private val painters = HashMap<Int, SungPainter>()
    private val notePainter = SungPainter(null)
    private val scope = CanvasDrawScope()
    private val colors = SungColors(Color.White, Color.White, Color.White, content.album.primary)
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val round = Path()

    /** The ground of a card [height] high, with this much of the blurred cover and of the dark over the album's colours. */
    fun ground(canvas: Canvas, height: Float, blurred: Float, dark: Float) {
        val width = CARD_WIDTH.toFloat()
        if (blurred < 1 && dark < 1) canvas.drawCardGround(content.album, width, height)
        val image = cover?.blurred
        if (blurred > 0 && image != null) {
            val side = maxOf(width, height) * 1.1f
            smooth.alpha = (blurred * 255).toInt()
            canvas.drawBitmap(image, null, RectF((width - side) / 2, (height - side) / 2, (width + side) / 2, (height + side) / 2), smooth)
            // The words are white, whatever the cover.
            canvas.drawColor(Night.copy(alpha = 0.46f * blurred).toArgb())
        }
        if (dark > 0) {
            canvas.drawColor(Color(0xFF060508).copy(alpha = dark).toArgb())
            val glow = Paint(Paint.DITHER_FLAG)
            val light = content.album.primary
            glow.shader = RadialGradient(width * 0.5f, height * 1.02f, width * 0.95f, light.copy(alpha = 0.26f * dark).toArgb(), light.copy(alpha = 0f).toArgb(), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, width, height, glow)
        }
    }

    /** The words of [laid] in the looks of [style], each standing still at its [moment]. */
    fun words(canvas: Canvas, laid: LaidCard, style: (CardWord) -> WordStyle, moment: (CardWord) -> Float) {
        laid.voices.forEachIndexed { index, placed -> voice(canvas, index, placed, style, moment) }
        // Its terms ask for the name wherever a translation is shown.
        if (laid.voices.any { it.note != null }) {
            val paint = TextPaint(SungLayout.paint(SungType(24f, 560, 0f, 1f))).apply { color = Color.White.copy(alpha = 0.5f).toArgb() }
            canvas.drawText(GOOGLE_TRANSLATE, CARD_WIDTH - MARGIN - paint.measureText(GOOGLE_TRANSLATE), laid.height - MARGIN / 2 + 8f, paint)
        }
    }

    private fun voice(canvas: Canvas, index: Int, placed: LaidVoice, style: (CardWord) -> WordStyle, moment: (CardWord) -> Float) {
        val palettes = placed.cues.mapIndexed { cue, word ->
            val look = style(word)
            if (look.look == WordLook.Plain) null
            else look.tint?.let { tint(content.album, it) } ?: placed.layout.model.style(cue)?.palette()?.readableOn(Color.White)
        }
        val bursts = placed.cues.mapIndexedNotNull { cue, word -> if (style(word).look == WordLook.Effect) RunningBurst(cue, moment(word) * CARD_BURST_MS, CARD_BURST_MS) else null }
        val painter = painters.getOrPut(index) { SungPainter(sheet?.let(::SymbolPainter)) }
        canvas.withTranslation(MARGIN, placed.y) {
            scope.draw(CardDensity, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(this), Size(placed.layout.width, placed.layout.height)) {
                painter.run {
                    draw(placed.layout, SungFrame(colors, base = Color.White.copy(alpha = if (placed.voice.backing) 0.78f else 1f), static = true, bursts = bursts), palettes)
                }
            }
        }
        val note = placed.note ?: return
        canvas.withTranslation(MARGIN, placed.y + placed.layout.height + NOTE_GAP * placed.layout.em) {
            scope.draw(CardDensity, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(this), Size(note.width, note.height)) {
                notePainter.run { draw(note, SungFrame(colors, base = Color.White.copy(alpha = 0.72f), static = true), emptyList()) }
            }
        }
    }

    /** The song under the words of a card [height] high: its cover, its name, and at the other side the app's. */
    fun song(canvas: Canvas, height: Float, alpha: Float) {
        if (alpha <= 0) return
        val top = height - MARGIN - COVER
        fun type(size: Float, weight: Int, share: Float) = TextPaint(SungLayout.paint(SungType(size, weight, -0.01f, 1f))).apply { color = Color.White.copy(alpha = share * alpha).toArgb() }
        val app = type(38f, 760, 0.62f)
        val name = "Lyri"
        canvas.drawText(name, CARD_WIDTH - MARGIN - app.measureText(name), top + COVER / 2 + 13f, app)
        var left = MARGIN
        cover?.sharp?.let { image ->
            canvas.withSave {
                translate(MARGIN, top)
                round.rewind()
                round.addRoundRect(RectF(0f, 0f, COVER, COVER), 22f, 22f, Path.Direction.CW)
                clipPath(round)
                val scale = maxOf(COVER / image.width, COVER / image.height)
                translate((COVER - image.width * scale) / 2, (COVER - image.height * scale) / 2)
                scale(scale, scale)
                smooth.alpha = (alpha * 255).toInt()
                drawBitmap(image, 0f, 0f, smooth)
            }
            left += COVER + 28f
        }
        val room = CARD_WIDTH - MARGIN - app.measureText(name) - 36f - left
        fun line(text: String, paint: TextPaint, y: Float) = canvas.drawText(TextUtils.ellipsize(text, paint, room, TextUtils.TruncateAt.END).toString(), left, y, paint)
        if (content.artist.isBlank()) line(content.title, type(42f, 700, 1f), top + COVER / 2 + 14f)
        else {
            line(content.title, type(42f, 700, 1f), top + COVER / 2 - 6f)
            line(content.artist, type(34f, 520, 0.72f), top + COVER / 2 + 42f)
        }
    }
}

private const val GOOGLE_TRANSLATE = "Google Translate"

/** The colours a word can take from the album instead of its theme's. */
internal fun AlbumColors.tints(): List<Color> = listOf(primary, secondary, tertiary, Color.White)

private fun tint(album: AlbumColors, index: Int): EmphasisPalette {
    val color = album.tints()[index]
    return EmphasisPalette(mixOklab(Color.White, color, 0.35f), mixOklab(Color.White, color, 0.75f), color).readableOn(Color.White)
}

/** The card as a picture. Takes a moment; not for the main thread. */
internal fun lyricCard(content: LyricCardContent, design: CardDesign, sheet: MotionSheet?, cover: CardCover? = content.cover?.let(::CardCover)): Bitmap {
    val voices = cardVoices(content)
    val laid = layCard(content, voices, design.frame, litWords(voices, design), sheet)
    val bitmap = createBitmap(CARD_WIDTH, design.frame.shape.height)
    val canvas = Canvas(bitmap)
    CardPainter(content, cover, sheet).run {
        ground(canvas, laid.height, if (design.ground == CardGround.Cover && cover != null) 1f else 0f, if (design.ground == CardGround.Dark) 1f else 0f)
        words(canvas, laid, design::of) { word -> design.of(word).at ?: laid.best[word.id] ?: 0.5f }
        song(canvas, laid.height, if (design.frame.song) 1f else 0f)
    }
    return bitmap
}

private fun Canvas.drawCardGround(album: AlbumColors, width: Float, height: Float) {
    val paint = Paint(Paint.DITHER_FLAG)
    paint.shader = LinearGradient(
        0f, 0f, width, height, mixOklab(Night, album.primary, 0.42f).toArgb(), mixOklab(Night, album.tertiary, 0.2f).toArgb(), Shader.TileMode.CLAMP,
    )
    drawRect(0f, 0f, width, height, paint)
    for ((color, x, y) in listOf(Triple(album.primary.copy(alpha = 0.4f), 0.9f, 0.05f), Triple(album.secondary.copy(alpha = 0.3f), 0.05f, 0.95f))) {
        paint.shader = RadialGradient(width * x, height * y, width * 0.9f, color.toArgb(), color.copy(alpha = 0f).toArgb(), Shader.TileMode.CLAMP)
        drawRect(0f, 0f, width, height, paint)
    }
}
