package com.lechixy.lyri.recording

import android.graphics.Canvas
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.abs

/** Sound as it is recorded: 16 bit stereo. */
internal const val SOUND_RATE = 48_000
private const val SOUND_FRAME = 4
private const val WAIT_US = 10_000L
/** How far the time a device gives for its sound may be from when that was read. */
private const val TIME_OFF_NS = 1_000_000_000L
/** How long the last sound may take to arrive after the picture ended. */
private const val SOUND_LAG_NS = 400_000_000L

/**
 * Makes an MP4 of [width] by [height] in [target] from pictures drawn with [draw] and from what [sound] hears. Both run on
 * the device's monotonic clock; the video starts with the first picture. [sound] must be running, and stays the caller's.
 */
internal class VideoRecorder(private val width: Int, private val height: Int, private val sound: AudioRecord?, target: FileDescriptor) {
    private val muxer = MediaMuxer(target, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val threads = Executors.newCachedThreadPool()
    private val jobs = mutableListOf<Future<*>>()
    private val video = encoder(
        MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, width * height * 7)
            setInteger(MediaFormat.KEY_FRAME_RATE, 60)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        },
    )
    private val surface: Surface
    private val audio = if (sound == null) null else encoder(
        MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SOUND_RATE, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        },
    )

    @Volatile private var startNs = 0L
    @Volatile private var endNs = Long.MAX_VALUE
    @Volatile private var abandoned = false

    /** The loudest sample so far; an app that keeps its sound to itself is heard as silence. */
    @Volatile var loudest = 0
        private set

    private val tracks = Tracks(muxer, if (sound == null) 1 else 2)

    init {
        surface = video.createInputSurface()
        video.start()
        audio?.start()
        // The codec dates pictures by its own first one.
        var first = -1L
        jobs += threads.submit { drain(video) { if (first < 0) first = it; it - first } }
        if (audio != null && sound != null) {
            jobs += threads.submit { listen(sound, audio) }
            jobs += threads.submit { drain(audio) { it } }
        }
    }

    private fun encoder(format: MediaFormat) = MediaCodec.createEncoderByType(format.getString(MediaFormat.KEY_MIME)!!).apply {
        configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    }

    /** Adds what [picture] draws on a canvas of the video's size as the picture of this moment. */
    fun draw(picture: (Canvas) -> Unit) {
        val canvas = surface.lockHardwareCanvas()
        try {
            picture(canvas)
        } finally {
            surface.unlockCanvasAndPost(canvas)
        }
        if (startNs == 0L) startNs = System.nanoTime()
    }

    /** Completes the file. Blocks for a moment. */
    fun finish() {
        endNs = System.nanoTime()
        try {
            video.signalEndOfInputStream()
            jobs.forEach { it.get() }
            tracks.stop()
        } catch (error: ExecutionException) {
            throw IllegalStateException("The video could not be written", error)
        } finally {
            release()
        }
    }

    /** Leaves the file as it is, which is of no use. */
    fun abandon() {
        abandoned = true
        jobs.forEach { job -> runCatching { job.get() } }
        release()
    }

    private fun release() {
        abandoned = true
        jobs.forEach { job -> runCatching { job.get() } }
        threads.shutdown()
        // Before the codec: what draws on the surface still holds one of its buffers.
        surface.release()
        runCatching { video.stop() }
        video.release()
        audio?.let { runCatching { it.stop() }; it.release() }
        runCatching { muxer.release() }
    }

    /** Hands on what comes out of [codec] until it ends; [time] turns its microseconds into the video's. */
    private fun drain(codec: MediaCodec, time: (Long) -> Long) {
        val info = MediaCodec.BufferInfo()
        var track = -1
        while (!abandoned) {
            val index = codec.dequeueOutputBuffer(info, WAIT_US)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) track = tracks.add(codec.outputFormat)
            if (index < 0) continue
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                info.presentationTimeUs = time(info.presentationTimeUs)
                tracks.write(track, codec.getOutputBuffer(index)!!, info)
            }
            codec.releaseOutputBuffer(index, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
        }
    }

    private fun listen(from: AudioRecord, codec: MediaCodec) {
        val heard = ByteArray(SOUND_RATE / 50 * SOUND_FRAME)
        val stamp = AudioTimestamp()
        var frames = 0L
        // When the first frame of all was heard; from there on the samples are the clock.
        var origin = 0L
        while (!abandoned) {
            val size = from.read(heard, 0, heard.size)
            if (size < 0) throw IllegalStateException("The sound ended: $size")
            if (origin == 0L) {
                val now = System.nanoTime()
                val read = now - nanos(frames + size / SOUND_FRAME)
                val told = if (from.getTimestamp(stamp, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) stamp.nanoTime - nanos(stamp.framePosition) else 0L
                // The stamp of a stream that has only just started may not mean anything yet.
                if (told in read - TIME_OFF_NS..now) origin = told
                else if (frames > SOUND_RATE / 4) origin = read
            }
            val at = origin + nanos(frames)
            frames += size / SOUND_FRAME
            val late = System.nanoTime() - SOUND_LAG_NS > endNs
            if (origin == 0L || startNs == 0L || at < startNs) {
                if (late) return end(codec)
                continue
            }
            if (at >= endNs || late) return end(codec)
            for (place in 1 until size step 2) loudest = maxOf(loudest, abs((heard[place].toInt() shl 8) or (heard[place - 1].toInt() and 0xFF)))
            feed(codec, heard, size, (at - startNs) / 1_000, 0)
        }
    }

    private fun end(codec: MediaCodec) = feed(codec, ByteArray(0), 0, ((endNs - startNs) / 1_000).coerceAtLeast(0), MediaCodec.BUFFER_FLAG_END_OF_STREAM)

    private fun feed(codec: MediaCodec, bytes: ByteArray, size: Int, timeUs: Long, flags: Int) {
        while (!abandoned) {
            val index = codec.dequeueInputBuffer(WAIT_US)
            if (index < 0) continue
            codec.getInputBuffer(index)!!.apply { clear(); put(bytes, 0, size) }
            codec.queueInputBuffer(index, 0, size, timeUs, flags)
            return
        }
    }

    private fun nanos(frames: Long) = frames * 1_000_000_000L / SOUND_RATE

    companion object {
        val soundFormat: AudioFormat = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SOUND_RATE).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
    }
}

/** The file's [expected] tracks. It can only start once all of them are known, so what comes before that waits here. */
private class Tracks(private val muxer: MediaMuxer, private val expected: Int) {
    private class Sample(val track: Int, val bytes: ByteBuffer, val info: MediaCodec.BufferInfo)
    private val waiting = mutableListOf<Sample>()
    private var known = 0
    private var started = false

    @Synchronized fun add(format: MediaFormat): Int {
        val track = muxer.addTrack(format)
        if (++known == expected) {
            muxer.start()
            started = true
            waiting.forEach { muxer.writeSampleData(it.track, it.bytes, it.info) }
            waiting.clear()
        }
        return track
    }

    @Synchronized fun write(track: Int, bytes: ByteBuffer, info: MediaCodec.BufferInfo) {
        bytes.position(info.offset).limit(info.offset + info.size)
        if (started) return muxer.writeSampleData(track, bytes, info)
        val copy = ByteBuffer.allocateDirect(info.size).put(bytes).apply { flip() }
        waiting += Sample(track, copy, MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) })
    }

    @Synchronized fun stop() {
        check(started) { "Nothing was recorded" }
        muxer.stop()
    }
}
