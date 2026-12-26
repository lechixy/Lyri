package com.lechixy.lyri.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.lechixy.lyri.MainActivity
import com.lechixy.lyri.R
import com.lechixy.lyri.data.favorites.FavoriteLine
import com.lechixy.lyri.data.favorites.FavoriteLines
import com.lechixy.lyri.data.favorites.ofDay
import com.lechixy.lyri.module.ApplicationScope
import com.lechixy.lyri.screens.nowplaying.DefaultAlbumColors
import com.lechixy.lyri.screens.nowplaying.Night
import com.lechixy.lyri.screens.nowplaying.mixOklab
import dagger.hilt.android.AndroidEntryPoint
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** One of the user's favourite lines a day, on the home screen. */
@AndroidEntryPoint
class LineWidget : AppWidgetProvider() {
    @Inject lateinit var favorites: FavoriteLines
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                manager.updateAppWidget(ids, views(context, favorites.all.first().ofDay(LocalDate.now().toEpochDay())))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("LineWidget", "Cannot show a favourite line", error)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Shows what the favourites are now, where the widget is on a home screen. */
        fun refresh(context: Context, lines: List<FavoriteLine>) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, LineWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context, lines.ofDay(LocalDate.now().toEpochDay())))
        }

        internal fun views(context: Context, line: FavoriteLine?) = RemoteViews(context.packageName, R.layout.widget_line).apply {
            val color = line?.let { Color(it.primary) } ?: DefaultAlbumColors.primary
            setInt(R.id.widget_color, "setColorFilter", mixOklab(Night, color, 0.34f).toArgb())
            setTextViewText(R.id.widget_text, line?.text ?: context.getString(R.string.widget_empty))
            setTextViewText(R.id.widget_song, line?.let { listOf(it.title, it.artist).filter(String::isNotBlank).joinToString(" · ") }.orEmpty())
            setTextColor(R.id.widget_song, mixOklab(Color.White, color, 0.5f).toArgb())
            setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        }
    }
}
