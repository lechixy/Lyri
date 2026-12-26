package com.lechixy.lyri.recording

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.IOException

/** A new video in the gallery, which only shows there once it is [keep]t. */
internal class VideoFile private constructor(private val context: Context, val uri: Uri, val file: ParcelFileDescriptor) {
    fun keep() {
        file.close()
        context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
    }

    fun discard() {
        runCatching { file.close() }
        context.contentResolver.delete(uri, null, null)
    }

    companion object {
        fun create(context: Context, song: String): VideoFile {
            val name = song.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().take(60).ifEmpty { "Lyri" }
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Lyri")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: throw IOException("No place for the video")
            val file = context.contentResolver.openFileDescriptor(uri, "rw") ?: throw IOException("The video cannot be written")
            return VideoFile(context, uri, file)
        }
    }
}
