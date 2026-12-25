package com.lechixy.lyri.data.lyrics

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.data.library.BuiltinWord
import com.lechixy.lyri.data.library.Customization
import com.lechixy.lyri.data.library.LibraryRepository
import com.lechixy.lyri.data.library.UserKeyword
import com.lechixy.lyri.data.library.WordKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SongChoicesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "choices-test.db"

    @After fun clean() { context.deleteDatabase(name) }

    /** An update of the app must keep the cached lyrics and add the table for the user's choices. */
    @Test fun olderDatabaseGainsChoices() = runBlocking {
        context.deleteDatabase(name)
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).also { it.parentFile?.mkdirs() }, null).use {
            it.execSQL("CREATE TABLE lyrics_cache (`key` TEXT NOT NULL, `json` TEXT NOT NULL, `expiresAt` INTEGER NOT NULL, PRIMARY KEY(`key`))")
            it.execSQL("INSERT INTO lyrics_cache VALUES ('old', '{}', 5)")
            it.version = 1
        }
        val database = Room.databaseBuilder(context, LyriDatabase::class.java, name).build()
        try {
            assertEquals(5L, database.lyricsDao().get("old")?.expiresAt)
            val choices = RoomSongChoices(database.songChoiceDao(), Json)
            assertEquals(SongChoice(), choices.get("song"))
            val choice = SongChoice(-300, 7, Lyrics.Timed(listOf(LyricLine("a", 0, 1, listOf(LyricWord("a", 0, 1))))))
            choices.put("song", choice)
            assertEquals(choice, choices.get("song"))
            choices.put("song", SongChoice())
            assertEquals(null, database.songChoiceDao().get("song"))
            val library = LibraryRepository(database.libraryDao(), Json)
            library.addKeyword("love", "kalp")
            library.addKeyword("fire", "Kalp")
            library.setWord(BuiltinWord("love", WordKind.Verb, "sev"), false)
            assertEquals(Customization(keywords = listOf(UserKeyword("fire", "Kalp")), disabledWords = setOf(BuiltinWord("love", WordKind.Verb, "sev"))), library.customization.first())
            library.reset("love")
            library.reset("fire")
            assertEquals(Customization(), library.customization.first())
        } finally {
            database.close()
        }
    }
}
