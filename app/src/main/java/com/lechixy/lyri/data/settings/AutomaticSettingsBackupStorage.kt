package com.lechixy.lyri.data.settings

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.util.AtomicFile
import com.lechixy.lyri.BuildConfig
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** Where the automatic backup lives: a file in Downloads that outlives the app, unless the user chose another place. As in Kicker. */
internal class AutomaticSettingsBackupStorage(private val context: Context) {
    val fileName = if (BuildConfig.DEBUG) "lyri_test_settings.json" else "lyri_settings.json"
    val directory = "${Environment.DIRECTORY_DOWNLOADS}/${if (BuildConfig.DEBUG) "Lyri Test" else "Lyri"}/"

    /** Android's own backup puts this copy back before the first start, when there is one. */
    val restoredCopy = AtomicFile(File(context.filesDir, fileName))
    private val location = AtomicFile(File(context.noBackupFilesDir, "settings_backup_location"))
    private val restoreDecision = AtomicFile(File(context.noBackupFilesDir, "settings_restore_offered"))
    private val downloads = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val resolver = context.contentResolver

    fun readCustomLocation(): Uri? = location.readTextOrNull()?.let(Uri::parse)

    fun saveCustomLocation(uri: Uri?) {
        if (uri == null) location.delete() else location.writeText(uri.toString())
    }

    val hasRestoreDecision: Boolean get() = restoreDecision.baseFile.exists()

    /** What the settings were when the user skipped a restore; null when they did not. */
    fun skippedSettings(): String? = restoreDecision.readTextOrNull()?.takeIf { it.isNotEmpty() }

    fun saveRestoreDecision(skippedSettings: String? = null) = restoreDecision.writeText(skippedSettings.orEmpty())

    fun saveRestoreCopy(json: String) = restoredCopy.writeText(json)

    fun findSharedBackup(): Uri? = resolver.query(
        downloads,
        arrayOf(MediaColumns._ID),
        "${MediaColumns.RELATIVE_PATH} = ? AND ${MediaColumns.OWNER_PACKAGE_NAME} = ? AND (${MediaColumns.DISPLAY_NAME} = ? OR ${MediaColumns.DISPLAY_NAME} LIKE ?)",
        arrayOf(directory, context.packageName, fileName, "${fileName.substringBeforeLast('.')} (%).json"),
        "${MediaColumns._ID} DESC",
    )?.use { rows -> if (rows.moveToFirst()) ContentUris.withAppendedId(downloads, rows.getLong(0)) else null }

    fun saveSharedBackup(json: String) {
        findSharedBackup()?.let { return resolver.writeBackup(it, json) }
        val uri = resolver.insert(downloads, ContentValues().apply {
            put(MediaColumns.DISPLAY_NAME, fileName)
            put(MediaColumns.MIME_TYPE, SettingsBackupManager.MIME_TYPE)
            put(MediaColumns.RELATIVE_PATH, directory)
            put(MediaColumns.IS_PENDING, 1)
        }) ?: throw IOException("Cannot create the automatic settings backup")
        try {
            resolver.writeBackup(uri, json)
            val published = resolver.update(uri, ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }, null, null)
            if (published == 0) throw IOException("Cannot publish the automatic settings backup")
        } catch (failure: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw failure
        }
    }

    private fun AtomicFile.writeText(value: String) {
        val output = startWrite()
        try {
            output.write(value.encodeToByteArray())
            finishWrite(output)
        } catch (failure: Exception) {
            failWrite(output)
            throw failure
        }
    }

    private fun AtomicFile.readTextOrNull(): String? = try {
        readFully().decodeToString()
    } catch (_: FileNotFoundException) {
        null
    }
}

internal fun ContentResolver.writeBackup(uri: Uri, json: String) {
    val output = openOutputStream(uri, "wt") ?: throw IOException("Cannot open the backup for writing")
    output.bufferedWriter().use { it.write(json) }
}
