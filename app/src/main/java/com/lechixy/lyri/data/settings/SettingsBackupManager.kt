package com.lechixy.lyri.data.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.lechixy.lyri.BuildConfig
import com.lechixy.lyri.data.favorites.FavoriteLines
import com.lechixy.lyri.data.library.LibraryRepository
import com.lechixy.lyri.data.lyrics.RoomSongChoices
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the settings, the library, the choices for single songs and the favourite lines in a file that outlives the app, and brings them back
 * after a new install. It works as Kicker's does, so a change here belongs there as well.
 */
@Singleton
class SettingsBackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: SettingsRepository,
    private val library: LibraryRepository,
    private val songs: RoomSongChoices,
    private val favorites: FavoriteLines,
) {
    private val storage by lazy { AutomaticSettingsBackupStorage(context) }
    private val startupBackup = CompletableDeferred<StartupBackup>()
    private val restoreHandled = CompletableDeferred<Unit>()
    private val writeLock = Mutex()
    private val selectedLocation = MutableStateFlow<Uri?>(null)
    val customLocation = selectedLocation.asStateFlow()
    val fileName get() = storage.fileName
    val defaultPath get() = storage.directory + fileName

    /** What a new install can offer to bring back. */
    internal sealed interface StartupBackup {
        data object None : StartupBackup
        data object PickFile : StartupBackup
        data class Found(val uri: Uri) : StartupBackup
    }

    /** Looks for an earlier backup, waits until the user has decided about it, and from then on writes every change. */
    @OptIn(FlowPreview::class)
    internal suspend fun runAutomaticBackup() {
        selectedLocation.value = runCatching { storage.readCustomLocation() }
            .onFailure { Log.w(TAG, "Cannot read the automatic backup location", it) }.getOrNull()
        val oldBackup = runCatching {
            when {
                storage.hasRestoreDecision -> null
                selectedLocation.value != null -> selectedLocation.value
                else -> storage.findSharedBackup() ?: storage.restoredCopy.baseFile.takeIf { it.isFile }?.let(Uri::fromFile)
            }
        }.onFailure { Log.w(TAG, "Cannot locate an earlier settings backup", it) }.getOrNull()
        val offer = when {
            oldBackup != null -> StartupBackup.Found(oldBackup)
            storage.hasRestoreDecision -> StartupBackup.None
            // The file of an earlier install may still be there, but the system does not show it to a new one.
            else -> StartupBackup.PickFile
        }
        startupBackup.complete(offer)
        // The earlier file stays as it is until the user restores it or skips the offer.
        if (offer != StartupBackup.None) restoreHandled.await()

        // After a skipped restore the old backup stays until something really changes.
        var skippedSettings = runCatching { storage.skippedSettings() }
            .onFailure { Log.w(TAG, "Cannot read the restore decision", it) }.getOrNull()
        var lastSaved = skippedSettings
        val preferences = repository.snapshots.retryWhen { failure, _ ->
            if (failure is IOException) delay(1_000)
            failure is IOException
        }
        combine(preferences, library.customization, songs.all, favorites.all) { _, _, _, _ -> }.debounce(750).collect {
            writeLock.withLock {
                try {
                    val json = export()
                    if (json == lastSaved) return@withLock
                    storage.saveRestoreCopy(json)
                    saveToLocation(selectedLocation.value, json)
                    if (skippedSettings != null) {
                        storage.saveRestoreDecision()
                        skippedSettings = null
                    }
                    lastSaved = json
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.w(TAG, "Cannot save the automatic settings backup", failure)
                }
            }
        }
    }

    internal suspend fun startupRestoreOffer(): StartupBackup = startupBackup.await().takeUnless { restoreHandled.isCompleted } ?: StartupBackup.None

    /** Brings back the backup that was found; returns its language, or null when it has none. */
    suspend fun restoreFoundBackup(): String? {
        val language = importFrom((startupBackup.await() as StartupBackup.Found).uri)
        finishStartupRestore()
        return language
    }

    internal suspend fun restorePickedBackup(uri: Uri): String? {
        val language = importFrom(uri)
        withContext(Dispatchers.IO) {
            val path = if (uri.authority == "com.android.externalstorage.documents") {
                runCatching { DocumentsContract.getDocumentId(uri).removePrefix("primary:") }.getOrNull()
            } else null
            // The file of the earlier install goes on being the automatic one.
            if (path == defaultPath) runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                storage.saveCustomLocation(uri)
                selectedLocation.value = uri
            }.onFailure { Log.w(TAG, "Cannot go on writing to the earlier backup", it) }
        }
        finishStartupRestore()
        return language
    }

    /** Ends the offer; with [preserveBackup] the earlier file stays until something changes. */
    suspend fun finishStartupRestore(preserveBackup: Boolean = false) = withContext(Dispatchers.IO) {
        storage.saveRestoreDecision(if (preserveBackup) export() else null)
        restoreHandled.complete(Unit)
        Unit
    }

    /** Moves the automatic backup to [uri], or back to Downloads with null. */
    suspend fun setAutomaticLocation(uri: Uri?) = withContext(Dispatchers.IO) {
        writeLock.withLock {
            val previous = selectedLocation.value
            if (previous == uri) return@withLock
            val resolver = context.contentResolver
            val write = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            uri?.let { resolver.takePersistableUriPermission(it, write) }
            try {
                saveToLocation(uri, export())
                storage.saveCustomLocation(uri)
                selectedLocation.value = uri
            } catch (failure: Exception) {
                uri?.let { runCatching { resolver.releasePersistableUriPermission(it, write) } }
                throw failure
            }
            previous?.let { runCatching { resolver.releasePersistableUriPermission(it, write) } }
            Unit
        }
    }

    private fun saveToLocation(uri: Uri?, json: String) {
        if (uri == null) storage.saveSharedBackup(json) else context.contentResolver.writeBackup(uri, json)
    }

    private suspend fun export() =
        SettingsBackup.encode(repository.snapshot(), library.customization.first(), songs.all.first(), favorites.all.first(), if (BuildConfig.DEBUG) "test" else "stable")

    suspend fun exportTo(uri: Uri) = withContext(Dispatchers.IO) { context.contentResolver.writeBackup(uri, export()) }

    /** Takes over everything in the file at [uri]; returns its language, or null when it has none. */
    suspend fun importFrom(uri: Uri): String? = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open the backup for reading")
        val text = input.bufferedReader().use { reader ->
            val buffer = CharArray(8192)
            val text = StringBuilder()
            while (true) {
                val read = reader.read(buffer)
                if (read == -1) break
                require(text.length + read <= MAX_BACKUP_CHARS) { "The settings backup is too large" }
                text.append(buffer, 0, read)
            }
            text.toString()
        }
        val backup = SettingsBackup.decode(text)
        val updated = repository.editSettings { backup.writeTo(this) }
        backup.library?.let { library.restore(it) }
        songs.restore(backup.songs)
        favorites.restore(backup.favorites)
        updated[SettingsKeys.APP_LANGUAGE.key]
    }

    companion object {
        const val MIME_TYPE = "application/json"
        private const val TAG = "SettingsBackup"

        /** Lyrics chosen for songs are kept whole, with the time of every word. */
        private const val MAX_BACKUP_CHARS = 32 * 1024 * 1024
    }
}
