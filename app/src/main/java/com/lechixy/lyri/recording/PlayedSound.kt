package com.lechixy.lyri.recording

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.activity.result.ActivityResult
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lechixy.lyri.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout

/** The system's question whether the app may hear what others play. It is worded for the whole screen, which is not looked at. */
internal fun Context.soundConsent(): Intent = getSystemService(MediaProjectionManager::class.java).run {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) else createScreenCaptureIntent()
}

/** What the device's music apps play, heard until it is [close]d. */
internal class PlayedSound private constructor(private val context: Context, private val projection: MediaProjection, val record: AudioRecord) : AutoCloseable {
    override fun close() {
        runCatching { record.stop() }
        record.release()
        projection.stop()
        RecordingService.stop(context)
    }

    companion object {
        /** Starts to listen with the user's [consent] and the microphone permission, which Android asks for here too. */
        @SuppressLint("MissingPermission")
        suspend fun open(context: Context, consent: ActivityResult): PlayedSound {
            val data = consent.data
            check(consent.resultCode == Activity.RESULT_OK && data != null)
            var projection: MediaProjection? = null
            try {
                RecordingService.start(context)
                val allowed = checkNotNull(context.getSystemService(MediaProjectionManager::class.java).getMediaProjection(consent.resultCode, data))
                projection = allowed
                allowed.registerCallback(object : MediaProjection.Callback() {}, Handler(Looper.getMainLooper()))
                val heard = AudioPlaybackCaptureConfiguration.Builder(allowed).addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
                val record = AudioRecord.Builder().setAudioFormat(VideoRecorder.soundFormat).setBufferSizeInBytes(SOUND_RATE * 4).setAudioPlaybackCaptureConfig(heard).build()
                record.startRecording()
                return PlayedSound(context, allowed, record)
            } catch (error: Throwable) {
                projection?.stop()
                RecordingService.stop(context)
                throw error
            }
        }
    }
}

/** Android lets an app hear others only while such a service runs. */
class RecordingService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.record_screen), NotificationManager.IMPORTANCE_LOW))
        val notification = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_record_screen).setContentTitle(getString(R.string.record_notification)).build()
        try {
            ServiceCompat.startForeground(this, 2, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            started?.complete(Unit)
        } catch (error: RuntimeException) {
            Log.w("RecordingService", "Not allowed to start", error)
            started?.completeExceptionally(error)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "recording"
        private var started: CompletableDeferred<Unit>? = null

        internal suspend fun start(context: Context) {
            val waiting = CompletableDeferred<Unit>().also { started = it }
            ContextCompat.startForegroundService(context, Intent(context, RecordingService::class.java))
            withTimeout(5_000) { waiting.await() }
        }

        internal fun stop(context: Context) {
            context.stopService(Intent(context, RecordingService::class.java))
        }
    }
}
