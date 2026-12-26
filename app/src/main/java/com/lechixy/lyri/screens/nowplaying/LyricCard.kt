package com.lechixy.lyri.screens.nowplaying

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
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
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import com.lechixy.lyri.R
import com.lechixy.lyri.components.AppLoadingIndicator
import com.lechixy.lyri.components.DialogSurface
import com.lechixy.lyri.components.PredictiveDialog
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.screens.nowplaying.sung.SungColors
import com.lechixy.lyri.screens.nowplaying.sung.SungFrame
import com.lechixy.lyri.screens.nowplaying.sung.SungLayout
import com.lechixy.lyri.screens.nowplaying.sung.SungModel
import com.lechixy.lyri.screens.nowplaying.sung.SungPainter
import com.lechixy.lyri.screens.nowplaying.sung.SungType
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a picture of a few lines shows. */
@Stable
internal class LyricCardContent(
    val lines: List<LyricRow.Line>,
    val themes: Map<String, ThemeStyle>,
    val title: String,
    val artist: String,
    val album: AlbumColors,
    val cover: ImageBitmap? = null,
)

private const val CARD_WIDTH = 1080
private const val CARD_SQUARE = 1080
private const val CARD_TALL = 1920
private const val MARGIN = 84f
private const val COVER = 132f
private const val LARGEST = 116f
private const val SMALLEST = 34f
/** The room between two lines, in em. */
private const val LINE_GAP = 0.3f

/** One voice of a line on the card. */
private class CardVoice(val model: SungModel, val palettes: List<EmphasisPalette?>, val backing: Boolean)

/** The card as a picture. Takes a moment; not for the main thread. */
internal fun lyricCard(content: LyricCardContent, tall: Boolean): Bitmap {
    val height = if (tall) CARD_TALL else CARD_SQUARE
    val bitmap = createBitmap(CARD_WIDTH, height)
    val canvas = Canvas(bitmap)
    canvas.drawCardGround(content.album, CARD_WIDTH.toFloat(), height.toFloat())

    val foot = height - MARGIN - COVER
    canvas.drawCardSong(content, foot)
    val top = if (tall) 220f else MARGIN
    val room = foot - (if (tall) 160f else 64f) - top
    val width = CARD_WIDTH - 2 * MARGIN
    val voices = content.lines.flatMap { row ->
        // Without the time of each word all of them are drawn as sung.
        listOfNotNull(row.lead?.let { it to false }, row.backing?.let { it to true }).map { (layer, backing) ->
            CardVoice(SungModel(layer.line.copy(words = null), layer.cues, layer.effects, content.themes), layer.cues.map { content.themes[it.theme]?.palette()?.readableOn(Color.White) }, backing)
        }
    }
    var size = LARGEST
    var laid = voices.layouts(size, width)
    while (size > SMALLEST && (laid.sumOf { it.height.toDouble() } + LINE_GAP * size * (laid.size - 1) > room || voices.breaksWords(size, width))) {
        size = maxOf(SMALLEST, size * 0.94f)
        laid = voices.layouts(size, width)
    }
    val taken = laid.sumOf { it.height.toDouble() }.toFloat() + LINE_GAP * size * (laid.size - 1)
    var y = top + maxOf(0f, (room - taken) / 2)
    val colors = SungColors(Color.White, Color.White, Color.White, content.album.primary)
    val painter = SungPainter(null)
    val scope = CanvasDrawScope()
    laid.forEachIndexed { index, layout ->
        canvas.withTranslation(MARGIN, y) {
            scope.draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(this), androidx.compose.ui.geometry.Size(width, layout.height)) {
                painter.run { draw(layout, SungFrame(colors, base = Color.White.copy(alpha = if (voices[index].backing) 0.78f else 1f), static = true, motion = false), voices[index].palettes) }
            }
        }
        y += layout.height + LINE_GAP * size
    }
    return bitmap
}

private fun cardType(size: Float, backing: Boolean) = SungType(size, 720, -0.025f, 1.2f).let { if (backing) it.backing() else it }

private fun List<CardVoice>.layouts(size: Float, width: Float) = map { SungLayout(it.model, cardType(size, it.backing), width) }

/** Whether a word is too long for a line and would be cut in two. */
private fun List<CardVoice>.breaksWords(size: Float, width: Float) = any { voice ->
    val paint = SungLayout.paint(cardType(size, voice.backing))
    voice.model.text.split(' ').any { paint.measureText(it) > width }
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

/** The song under the words: its cover, its name, and at the other side the app's. */
private fun Canvas.drawCardSong(content: LyricCardContent, top: Float) {
    fun type(size: Float, weight: Int, alpha: Float) = TextPaint(SungLayout.paint(SungType(size, weight, -0.01f, 1f))).apply { color = Color.White.copy(alpha = alpha).toArgb() }
    val app = type(38f, 760, 0.62f)
    val name = "Lyri"
    drawText(name, CARD_WIDTH - MARGIN - app.measureText(name), top + COVER / 2 + 13f, app)
    var left = MARGIN
    content.cover?.let { cover ->
        val place = RectF(MARGIN, top, MARGIN + COVER, top + COVER)
        // A cover from the system may only be drawn by the graphics chip.
        val image = cover.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
        withSave {
            clipPath(Path().apply { addRoundRect(place, 22f, 22f, Path.Direction.CW) })
            val scale = maxOf(COVER / image.width, COVER / image.height)
            translate(place.centerX() - image.width * scale / 2, place.centerY() - image.height * scale / 2)
            scale(scale, scale)
            drawBitmap(image, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        left += COVER + 28f
    }
    val room = CARD_WIDTH - MARGIN - app.measureText(name) - 36f - left
    fun line(text: String, paint: TextPaint, y: Float) = drawText(TextUtils.ellipsize(text, paint, room, TextUtils.TruncateAt.END).toString(), left, y, paint)
    if (content.artist.isBlank()) line(content.title, type(42f, 700, 1f), top + COVER / 2 + 14f)
    else {
        line(content.title, type(42f, 700, 1f), top + COVER / 2 - 6f)
        line(content.artist, type(34f, 520, 0.72f), top + COVER / 2 + 42f)
    }
}

/** Shows the card and hands it to another app that the user picks. */
@Composable
internal fun LyricCardDialog(content: LyricCardContent, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tall by rememberSaveable { mutableStateOf(false) }
    val card by produceState<Bitmap?>(null, content, tall) { value = withContext(Dispatchers.Default) { lyricCard(content, tall) } }
    PredictiveDialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogSurface(Modifier.safeDrawingPadding().padding(24.dp).widthIn(max = 460.dp)) {
            Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f, fill = false), Alignment.Center) {
                    val shape = Modifier.aspectRatio(CARD_WIDTH.toFloat() / if (tall) CARD_TALL else CARD_SQUARE).clip(RoundedCornerShape(16.dp))
                    val image = card
                    if (image == null) Box(shape, Alignment.Center) { AppLoadingIndicator() }
                    else Image(image.asImageBitmap(), content.lines.joinToString("\n") { it.line.text }, shape)
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    FilterChip(!tall, { tall = false }, { Text(stringResource(R.string.card_square)) })
                    FilterChip(tall, { tall = true }, { Text(stringResource(R.string.card_tall)) })
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) {
                    TextButton(onDismiss) { Text(stringResource(R.string.action_close)) }
                    Button({ card?.let { image -> scope.launch { context.shareCard(image) } } }, enabled = card != null) { Text(stringResource(R.string.action_share)) }
                }
            }
        }
    }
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
