package com.lechixy.lyri.data.playback

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.HandlerThread
import androidx.core.app.NotificationManagerCompat
import com.lechixy.lyri.data.settings.SettingsRepository
import com.lechixy.lyri.module.ApplicationScope
import com.lechixy.lyri.service.LyriNotificationListener
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

interface PlaybackSource {
    val state: StateFlow<PlaybackSourceState>

    /** Re-reads notification access; call when the user may have changed it in system settings. */
    fun refreshPermission()

    /** Asks the app behind [origin] to do [command]; it answers, if at all, with a new [state]. */
    fun send(origin: PlaybackOrigin, command: PlaybackCommand)
}

/** Follows other apps' media sessions; needs notification access for [LyriNotificationListener]. */
@Singleton
class MediaSessionSource @Inject constructor(
    @ApplicationContext private val context: Context,
    settings: SettingsRepository,
    @ApplicationScope scope: CoroutineScope,
) : PlaybackSource {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val component = ComponentName(context, LyriNotificationListener::class.java)
    private val permissionCheck = MutableStateFlow(0)
    /**
     * Reads the sessions, one thing at a time. Each read waits for the other app and brings its cover along, which would
     * hold up the page just as it moves to the next song.
     */
    private val reader = Handler(HandlerThread("media sessions").apply { start() }.looper)

    @OptIn(ExperimentalCoroutinesApi::class)
    override val state: StateFlow<PlaybackSourceState> =
        combine(settings.settings.map { it.allowedPackages }.distinctUntilChanged(), permissionCheck) { allowed, _ -> allowed }
            .flatMapLatest(::sessions)
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), PlaybackSourceState.Idle)

    /** Call when returning from the notification access screen. */
    override fun refreshPermission() {
        permissionCheck.value++
    }

    override fun send(origin: PlaybackOrigin, command: PlaybackCommand) {
        reader.post { sendNow(origin, command) }
    }

    private fun sendNow(origin: PlaybackOrigin, command: PlaybackCommand) {
        val packageName = (origin as PlaybackOrigin.MediaSession).packageName
        val controllers = try {
            manager.getActiveSessions(component).filter { it.packageName == packageName }
        } catch (_: SecurityException) {
            return
        }
        // An app may have several sessions; the one on the page is the one the selector picks.
        val snapshots = controllers.map { snapshot(it) }
        val controls = controllers.getOrNull(snapshots.indexOf(SessionSelector.select(snapshots, null)))?.transportControls ?: return
        when (command) {
            PlaybackCommand.Play -> controls.play()
            PlaybackCommand.Pause -> controls.pause()
            PlaybackCommand.Next -> controls.skipToNext()
            PlaybackCommand.Previous -> controls.skipToPrevious()
            is PlaybackCommand.SeekTo -> controls.seekTo(command.positionMs)
        }
    }

    /** Packages with a media session right now; empty without notification access. */
    fun activeSessionPackages(): List<String> = try {
        manager.getActiveSessions(component).map { it.packageName }
    } catch (_: SecurityException) {
        emptyList()
    }

    fun hasPermission(): Boolean = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    private fun sessions(allowed: Set<String>?): Flow<PlaybackSourceState> = callbackFlow {
        // Only the reader's thread touches these.
        val callbacks = mutableMapOf<MediaController, MediaController.Callback>()
        // Kept, since a queue is long and changes far less often than what plays.
        val queues = mutableMapOf<MediaSession.Token, List<QueuedSong>>()
        fun publish() {
            trySend(SessionSelector.stateFor({ manager.getActiveSessions(component).map { snapshot(it, queues[it.sessionToken].orEmpty()) } }, allowed))
        }
        fun attach(controllers: List<MediaController>) {
            callbacks.forEach { (controller, callback) -> controller.unregisterCallback(callback) }
            callbacks.clear()
            queues.clear()
            controllers.forEach { controller ->
                val callback = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
                    override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
                    override fun onSessionDestroyed() = publish()
                    override fun onQueueChanged(queue: List<MediaSession.QueueItem>?) {
                        queues[controller.sessionToken] = songs(queue)
                        publish()
                    }
                }
                controller.registerCallback(callback, reader)
                callbacks[controller] = callback
                queues[controller.sessionToken] = songs(controller.queue)
            }
        }
        val listener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            attach(controllers.orEmpty())
            publish()
        }
        var registered = false
        reader.post {
            registered = try {
                manager.addOnActiveSessionsChangedListener(listener, component, reader)
                attach(manager.getActiveSessions(component))
                true
            } catch (_: SecurityException) {
                false
            }
            if (registered) publish() else trySend(PlaybackSourceState.NoPermission)
        }
        awaitClose {
            reader.post {
                if (registered) manager.removeOnActiveSessionsChangedListener(listener)
                callbacks.forEach { (controller, callback) -> controller.unregisterCallback(callback) }
            }
        }
    }

    private fun songs(queue: List<MediaSession.QueueItem>?): List<QueuedSong> = queue.orEmpty().map { item ->
        val about = item.description
        QueuedSong(
            item.queueId, about.title?.toString(), about.subtitle?.toString(),
            about.extras?.getString(MediaMetadata.METADATA_KEY_ALBUM), about.extras?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
        )
    }

    private fun snapshot(controller: MediaController, queue: List<QueuedSong> = emptyList()): SessionSnapshot {
        val metadata = controller.metadata
        val playback = controller.playbackState
        fun text(key: String) = metadata?.getString(key)
        return SessionSnapshot(
            packageName = controller.packageName,
            title = text(MediaMetadata.METADATA_KEY_TITLE),
            artist = text(MediaMetadata.METADATA_KEY_ARTIST) ?: text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            album = text(MediaMetadata.METADATA_KEY_ALBUM),
            durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
            state = playback?.state ?: PlaybackState.STATE_NONE,
            position = playback?.position ?: 0L,
            lastPositionUpdateTime = playback?.lastPositionUpdateTime ?: 0L,
            speed = playback?.playbackSpeed ?: 0f,
            artworkUri = text(MediaMetadata.METADATA_KEY_ALBUM_ART_URI) ?: text(MediaMetadata.METADATA_KEY_ART_URI),
            artwork = metadata?.bitmap(),
            actions = playback?.actions ?: 0L,
            next = queue.after(playback?.activeQueueItemId ?: MediaSession.QueueItem.UNKNOWN_ID.toLong(), text(MediaMetadata.METADATA_KEY_TITLE)),
        )
    }

    private fun MediaMetadata.bitmap(): Bitmap? =
        getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: getBitmap(MediaMetadata.METADATA_KEY_ART)
}
