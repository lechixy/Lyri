package com.lechixy.lyri.data.library

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.lechixy.lyri.data.emphasis.ThemeStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One change to the library. All kinds share a table, so that every read sees them at one moment. */
@Entity(tableName = "library", primaryKeys = ["kind", "id"])
data class LibraryEntry(val kind: String, val id: String, val json: String)

@Dao
interface LibraryDao {
    @Query("SELECT * FROM library ORDER BY rowid")
    fun all(): Flow<List<LibraryEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entries: List<LibraryEntry>)

    @Query("DELETE FROM library WHERE kind = :kind AND id = :id")
    suspend fun delete(kind: String, id: String)

    @Query("DELETE FROM library")
    suspend fun clear()

    @Transaction
    suspend fun delete(entries: List<LibraryEntry>) = entries.forEach { delete(it.kind, it.id) }
}

/** A backup made for a newer version of the app. */
class NewerBackupException : Exception()

@Serializable
private data class LibraryBackup(val version: Int, val library: Customization)

/** Keeps what the user changed in the library. */
class LibraryRepository(private val dao: LibraryDao, private val json: Json) {
    val customization: Flow<Customization> = dao.all().map(::read).distinctUntilChanged()

    private fun read(entries: List<LibraryEntry>): Customization {
        val kinds = entries.groupBy { it.kind }
        // An entry that cannot be read any more is as good as gone.
        fun <T> all(kind: String, decode: (LibraryEntry) -> T) = kinds[kind].orEmpty().mapNotNull { runCatching { decode(it) }.getOrNull() }
        return Customization(
            all(THEME) { json.decodeFromString<UserTheme>(it.json) },
            all(CHANGE) { it.id to json.decodeFromString<ThemeChange>(it.json) }.toMap(),
            all(KEYWORD) { json.decodeFromString<UserKeyword>(it.json) },
            all(WORD) { json.decodeFromString<BuiltinWord>(it.json) }.toSet(),
        )
    }

    private fun entry(theme: UserTheme) = LibraryEntry(THEME, theme.id, json.encodeToString(theme))
    private fun entry(theme: String, change: ThemeChange) = LibraryEntry(CHANGE, theme, json.encodeToString(change))
    private fun entry(keyword: UserKeyword) = LibraryEntry(KEYWORD, ownWordKey(keyword.phrase), json.encodeToString(keyword))
    private fun entry(word: BuiltinWord) = json.encodeToString(word).let { LibraryEntry(WORD, it, it) }

    suspend fun saveTheme(theme: UserTheme) = dao.put(listOf(entry(theme)))

    suspend fun setChange(theme: String, change: ThemeChange) =
        if (change == ThemeChange()) dao.delete(CHANGE, theme) else dao.put(listOf(entry(theme, change)))

    /** Gives [phrase] to [theme], taking it from any other. */
    suspend fun addKeyword(theme: String, phrase: String) {
        if (ownWordKey(phrase).isNotEmpty()) dao.put(listOf(entry(UserKeyword(theme, phrase.trim()))))
    }

    suspend fun removeKeyword(phrase: String) = dao.delete(KEYWORD, ownWordKey(phrase))

    suspend fun setWord(word: BuiltinWord, enabled: Boolean) = entry(word).let { if (enabled) dao.delete(it.kind, it.id) else dao.put(listOf(it)) }

    /** Forgets everything about [theme]; one the user made is gone with it. */
    suspend fun reset(theme: String) {
        val custom = customization.first()
        dao.delete(
            listOf(LibraryEntry(THEME, theme, ""), LibraryEntry(CHANGE, theme, "")) +
                custom.keywords.filter { it.theme == theme }.map(::entry) + custom.disabledWords.filter { it.theme == theme }.map(::entry),
        )
    }

    suspend fun resetAll() = dao.clear()

    suspend fun export(): String = json.encodeToString(LibraryBackup(BACKUP_VERSION, customization.first()))

    /** Adds what is in the backup [text]; it wins over what is here. Throws when it is no backup. */
    suspend fun import(text: String) {
        val version = json.decodeFromString<BackupVersion>(text).version
        if (version > BACKUP_VERSION) throw NewerBackupException()
        restore(json.decodeFromString<LibraryBackup>(text).library)
    }

    /** Adds the usable parts of [library]; it wins over what is here. */
    suspend fun restore(library: Customization) {
        dao.put(
            library.themes.filter { it.id.startsWith(USER_THEME_PREFIX) && it.name.isNotBlank() && it.style.isUsable() }.map(::entry) +
                library.changes.filterValues { it.style?.isUsable() != false }.map { entry(it.key, it.value) } +
                library.keywords.filter { ownWordKey(it.phrase).isNotEmpty() }.map(::entry) + library.disabledWords.map(::entry),
        )
    }

    @Serializable
    private data class BackupVersion(val version: Int)

    private companion object {
        const val THEME = "theme"
        const val CHANGE = "change"
        const val KEYWORD = "keyword"
        const val WORD = "word"
        const val BACKUP_VERSION = 1
    }
}

private val hexColor = Regex("#[0-9a-fA-F]{6}")

/** Whether a style from outside the app can be drawn. */
internal fun ThemeStyle.isUsable() = colors.size == 2 && (colors + listOfNotNull(middle)).all(hexColor::matches) &&
    symbols.size == 2 && symbols.all { it.length <= 16 } && (direction == 1 || direction == -1)
