package com.lechixy.lyri.data.settings

import android.content.ContextWrapper
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.data.favorites.FavoriteLine
import com.lechixy.lyri.data.favorites.FavoriteLines
import com.lechixy.lyri.data.library.LibraryRepository
import com.lechixy.lyri.data.library.UserKeyword
import com.lechixy.lyri.data.lyrics.LyriDatabase
import com.lechixy.lyri.data.lyrics.Lyrics
import com.lechixy.lyri.data.lyrics.RoomSongChoices
import com.lechixy.lyri.data.lyrics.SongChoice
import com.lechixy.lyri.data.settings.SettingsBackupManager.StartupBackup
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Everything lives in a folder of the test's own: neither the app's settings nor the file in Downloads are touched. */
@RunWith(AndroidJUnit4::class)
class SettingsBackupManagerTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(target.cacheDir, "backup-test-${System.nanoTime()}").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file = File(root, "shared.json")

    /** One install of the app, whose backup is [file]. */
    private inner class Install(name: String) {
        private val folder = File(root, name).apply { mkdirs() }
        private val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir(): File = folder
            override fun getFilesDir(): File = File(folder, "files").apply { mkdirs() }
        }
        private val database = Room.inMemoryDatabaseBuilder(target, LyriDatabase::class.java).build()
        private val json = Json { ignoreUnknownKeys = true }
        val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { File(folder, "test.preferences_pb") })
        val library = LibraryRepository(database.libraryDao(), json)
        val songs = RoomSongChoices(database.songChoiceDao(), json)
        val favorites = FavoriteLines(database.favoriteLineDao())
        val manager = SettingsBackupManager(context, settings, library, songs, favorites)

        fun start() {
            File(folder, "settings_backup_location").writeText(Uri.fromFile(file).toString())
            scope.launch { manager.runAutomaticBackup() }
        }
    }

    @After fun clean() {
        scope.cancel()
        root.deleteRecursively()
    }

    private suspend fun until(what: () -> Boolean) = withTimeout(10_000) { while (!what()) delay(50) }

    @Test fun changesAreSavedAndANewInstallBringsThemBack() = runBlocking {
        val first = Install("first")
        first.start()
        assertTrue(first.manager.startupRestoreOffer() is StartupBackup.Found)
        first.manager.finishStartupRestore()
        first.settings.set(SettingsKeys.THEME_MODE, "Amoled")
        first.settings.set(SettingsKeys.APP_LANGUAGE, "tr")
        first.library.addKeyword("love", "canım")
        first.songs.put("a", SongChoice(300, 7, Lyrics.Plain("words")))
        val line = FavoriteLine("T", "A", "liked", 5, 1, 2, 3)
        first.favorites.toggle(line)
        until { file.exists() && file.readText().let { "liked" in it && "Amoled" in it && "canım" in it && "words" in it } }

        val second = Install("second")
        second.start()
        assertTrue(second.manager.startupRestoreOffer() is StartupBackup.Found)
        // Until the user has decided, nothing is written over the earlier file.
        val before = file.readText()
        second.settings.set(SettingsKeys.PIP, false)
        delay(1_500)
        assertEquals(before, file.readText())

        assertEquals("tr", second.manager.restoreFoundBackup())
        assertEquals("Amoled", second.settings.get(SettingsKeys.THEME_MODE).first())
        assertEquals(true, second.settings.get(SettingsKeys.PIP).first())
        assertEquals(listOf(UserKeyword("love", "canım")), second.library.customization.first().keywords)
        assertEquals(SongChoice(300, 7, Lyrics.Plain("words")), second.songs.get("a"))
        assertEquals(listOf(line), second.favorites.all.first())
        assertEquals(StartupBackup.None, second.manager.startupRestoreOffer())
        second.settings.set(SettingsKeys.THEME_MODE, "Light")
        until { "Light" in file.readText() }
    }

    @Test fun aSkippedBackupStaysUntilSomethingChanges() = runBlocking {
        file.writeText("old")
        val install = Install("skips")
        install.start()
        install.manager.startupRestoreOffer()
        install.manager.finishStartupRestore(preserveBackup = true)
        delay(1_500)
        assertEquals("old", file.readText())
        install.settings.set(SettingsKeys.PIP, false)
        until { "\"pip\":false" in file.readText() }
    }

    @Test fun aBrokenFileChangesNothing() = runBlocking {
        val install = Install("broken")
        file.writeText("""{"version":1,"settings":{"pip":false,"theme_mode":"Pink"}}""")
        assertTrue(runCatching { install.manager.importFrom(Uri.fromFile(file)) }.isFailure)
        assertEquals(true, install.settings.get(SettingsKeys.PIP).first())
        val copy = File(root, "copy.json").apply { createNewFile() }
        install.manager.exportTo(Uri.fromFile(copy))
        assertEquals("system", install.manager.importFrom(Uri.fromFile(copy)))
    }
}
