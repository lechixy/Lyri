package com.lechixy.lyri.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.lechixy.lyri.MainActivity
import com.lechixy.lyri.R
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.data.settings.SettingsRepository
import com.lechixy.lyri.screens.nowplaying.DefaultAlbumColors
import com.lechixy.lyri.screens.nowplaying.MiniLyrics
import com.lechixy.lyri.screens.nowplaying.Night
import com.lechixy.lyri.screens.nowplaying.NowPlayingSession
import com.lechixy.lyri.screens.nowplaying.NowPlayingUiState
import com.lechixy.lyri.screens.nowplaying.animatedAlbum
import com.lechixy.lyri.screens.nowplaying.mixOklab
import com.lechixy.lyri.screens.nowplaying.rememberCover
import com.lechixy.lyri.theme.LyriTheme
import kotlin.math.hypot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The card's height as a share of its width; its words are as large as fit, so larger words take a higher card. */
private const val HEIGHT_SHARE = 0.36f
/** From Android 12 on, touches only go through a window of another app that is at most this solid. */
private const val LOCKED_ALPHA = 0.8f

/** The card with the lyrics, which the user drags to a side of the screen or onto the cross that closes it. */
internal class OverlayWindow(
    service: Context,
    private val session: NowPlayingSession,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val onClose: () -> Unit,
) {
    private val context = service.createDisplayContext(service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY))
        .createWindowContext(LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    private val manager = context.getSystemService(WindowManager::class.java)
    private val density get() = context.resources.displayMetrics.density

    private var card: Card? = null
    private var target: ImageView? = null
    private var glide: ValueAnimator? = null
    private var right = SettingsKeys.OVERLAY_RIGHT.defaultValue
    private var down = SettingsKeys.OVERLAY_DOWN.defaultValue
    private var placed = false

    var look by mutableStateOf(OverlayLook(320, 0.7f, nextLine = true, locked = false, particles = true))
        private set

    fun update(next: OverlayLook) {
        look = next
        relayout()
    }

    // The place is worked out from the left edge in every language, so the gravity must not turn around in right-to-left ones.
    @SuppressLint("RtlHardcoded")
    private val params = LayoutParams(0, 0, LayoutParams.TYPE_APPLICATION_OVERLAY, 0, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        title = "Lyri lyrics"
    }

    private fun area(): OverlayArea {
        val metrics = manager.currentWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        return OverlayArea(metrics.bounds.width() - insets.left - insets.right, metrics.bounds.height() - insets.top - insets.bottom, (8 * density).toInt())
    }

    private fun arrange() {
        val area = area()
        params.width = minOf((look.widthDp * density).toInt(), area.width - 2 * area.margin)
        params.height = (params.width * HEIGHT_SHARE * look.textScale).toInt()
        val (x, y) = area.at(right, down, params.width, params.height)
        params.x = x
        params.y = y
        params.flags = LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_HARDWARE_ACCELERATED or if (look.locked) LayoutParams.FLAG_NOT_TOUCHABLE else 0
        params.alpha = if (look.locked) LOCKED_ALPHA else 1f
    }

    private fun relayout() {
        val card = card ?: return
        glide?.cancel()
        arrange()
        manager.updateViewLayout(card, params)
    }

    fun onConfigurationChanged() = relayout()

    /** False when the system does not allow the window any more. */
    suspend fun show(): Boolean {
        if (card != null) return true
        if (!placed) {
            right = settings.get(SettingsKeys.OVERLAY_RIGHT).first()
            down = settings.get(SettingsKeys.OVERLAY_DOWN).first()
            placed = true
        }
        arrange()
        val next = Card()
        return try {
            manager.addView(next, params)
            card = next
            next.start()
            true
        } catch (error: WindowManager.BadTokenException) {
            Log.w("OverlayWindow", "Not allowed", error)
            false
        }
    }

    fun hide() {
        glide?.cancel()
        showTarget(false)
        card?.let {
            it.stop()
            manager.removeView(it)
        }
        card = null
    }

    private val targetSize get() = (64 * density).toInt()

    private fun showTarget(shown: Boolean) {
        if (!shown) {
            target?.let(manager::removeView)
            target = null
        } else if (target == null) {
            val view = ImageView(context).apply {
                setImageResource(R.drawable.ic_close)
                scaleType = ImageView.ScaleType.CENTER
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL }
            }
            val flags = LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE
            manager.addView(view, LayoutParams(targetSize, targetSize, LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = (32 * density).toInt()
                windowAnimations = android.R.style.Animation_Toast
            })
            target = view
        }
        markTarget(false)
    }

    private fun markTarget(marked: Boolean) {
        (target?.background as? GradientDrawable)?.setColor(if (marked) AndroidColor.rgb(0xD3, 0x2F, 0x4F) else AndroidColor.argb(0xCC, 0x20, 0x20, 0x28))
    }

    /** Whether a finger at a place on the screen is on the cross. */
    private fun onTarget(rawX: Float, rawY: Float): Boolean {
        val view = target ?: return false
        val place = IntArray(2).also(view::getLocationOnScreen)
        return hypot(rawX - place[0] - view.width / 2f, rawY - place[1] - view.height / 2f) < targetSize
    }

    private fun settle() {
        val area = area()
        val (side, share) = area.nearest(params.x, params.y, params.width, params.height)
        right = side
        down = share
        scope.launch {
            settings.set(SettingsKeys.OVERLAY_RIGHT, side)
            settings.set(SettingsKeys.OVERLAY_DOWN, share)
        }
        val fromX = params.x
        val fromY = params.y
        val (toX, toY) = area.at(side, share, params.width, params.height)
        glide = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                val card = card ?: return@addUpdateListener
                params.x = fromX + ((toX - fromX) * it.animatedFraction).toInt()
                params.y = fromY + ((toY - fromY) * it.animatedFraction).toInt()
                manager.updateViewLayout(card, params)
            }
            start()
        }
    }

    /** Holds the lyrics and takes every touch on them: a tap opens the app, a drag moves the card. */
    private inner class Card : FrameLayout(context), LifecycleOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry get() = saved.savedStateRegistry

        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        init {
            saved.performRestore(null)
            setViewTreeLifecycleOwner(this)
            setViewTreeSavedStateRegistryOwner(this)
            contentDescription = context.getString(R.string.overlay_channel)
            addView(ComposeView(context).apply { setContent { OverlayCard(session, look) } })
        }

        fun start() { registry.currentState = Lifecycle.State.RESUMED }
        fun stop() { registry.currentState = Lifecycle.State.DESTROYED }

        override fun onInterceptTouchEvent(event: MotionEvent) = true

        override fun performClick(): Boolean {
            super.performClick()
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    glide?.cancel()
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && hypot(event.rawX - downX, event.rawY - downY) > slop) {
                        dragging = true
                        showTarget(true)
                    }
                    if (dragging) {
                        val area = area()
                        params.x = (startX + event.rawX - downX).toInt().coerceIn(0, maxOf(0, area.width - params.width))
                        params.y = (startY + event.rawY - downY).toInt().coerceIn(0, maxOf(0, area.height - params.height))
                        manager.updateViewLayout(this, params)
                        markTarget(onTarget(event.rawX, event.rawY))
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) performClick()
                    else {
                        val closes = onTarget(event.rawX, event.rawY)
                        showTarget(false)
                        if (closes) onClose() else settle()
                    }
                }
                MotionEvent.ACTION_CANCEL -> if (dragging) {
                    showTarget(false)
                    settle()
                }
            }
            return true
        }
    }
}

@Composable
private fun OverlayCard(session: NowPlayingSession, look: OverlayLook) {
    val state by session.uiState.collectAsStateWithLifecycle()
    val playing = state as? NowPlayingUiState.Playing ?: return
    LyriTheme(darkTheme = true) {
        val cover = rememberCover(playing.nowPlaying)
        val album = animatedAlbum(cover?.album ?: DefaultAlbumColors)
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(mixOklab(Night, album.primary, 0.2f).copy(alpha = look.opacity))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) { MiniLyrics(playing, look.particles, look.nextLine, album.primary, Modifier.fillMaxSize()) }
        }
    }
}
