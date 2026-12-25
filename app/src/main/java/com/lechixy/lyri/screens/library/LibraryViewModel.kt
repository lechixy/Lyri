package com.lechixy.lyri.screens.library

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lechixy.lyri.data.emphasis.EmphasisSource
import com.lechixy.lyri.data.emphasis.LyricTheme
import com.lechixy.lyri.data.emphasis.PlainEmphasis
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.emphasis.normalize
import com.lechixy.lyri.data.library.BuiltinWord
import com.lechixy.lyri.data.library.Customization
import com.lechixy.lyri.data.library.LibraryRepository
import com.lechixy.lyri.data.library.NewerBackupException
import com.lechixy.lyri.data.library.ThemeChange
import com.lechixy.lyri.data.library.USER_THEME_PREFIX
import com.lechixy.lyri.data.library.UserTheme
import com.lechixy.lyri.data.library.WordKind
import com.lechixy.lyri.data.library.builtinWords
import com.lechixy.lyri.data.library.ownWordKey
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The filter for themes the user changed, and for those they made; any other filter is a group's name. */
internal const val CHANGED = "changed"
internal const val OWN = "own"

/** A theme as the library shows it. */
data class LibraryTheme(
    val id: String,
    val name: String,
    /** Its group on the site; [OWN] for the user's themes. */
    val group: String,
    val style: ThemeStyle,
    val particles: Boolean,
    val enabled: Boolean,
    val changed: Boolean,
    val words: List<BuiltinWord>,
    val off: Set<BuiltinWord>,
    val keywords: List<String>,
    /** The first words of a theme in English and Turkish. */
    private val sample: Pair<String, String>?,
    /** The normalized name, then [words] and [keywords] in their order, a line each. */
    private val search: String,
) {
    val own get() = group == OWN
    val wordCount get() = words.size - off.size + keywords.size

    fun sample(turkish: Boolean): String = keywords.firstOrNull() ?: sample?.let { if (turkish) it.second else it.first } ?: name

    /** [query] must be normalized. */
    fun matches(query: String) = query in search

    /** How many of the words in use contain [query], which must be normalized. */
    fun matchingWords(query: String): Int {
        if (query.isEmpty()) return wordCount
        if (query !in search) return 0
        return search.split('\n').drop(1).withIndex().count { (index, word) -> query in word && words.getOrNull(index) !in off }
    }
}

/** "comeHere" as "Come here". */
internal fun readableId(id: String): String =
    id.replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ").lowercase().replaceFirstChar { it.uppercase() }

private fun searchText(name: String, words: List<String>) = (listOf(name) + words).joinToString("\n") { normalize(it) }

/** [ThemeCatalog]'s themes with the user's changes; the user's own come first. */
internal class LibraryIndex(catalog: ThemeCatalog) {
    private class Entry(val theme: LyricTheme, val words: List<BuiltinWord>, val sample: Pair<String, String>?, val search: String)

    private val entries = catalog.themes.map { theme ->
        val words = catalog.builtinWords(theme)
        val phrases = words.filter { it.kind == WordKind.Phrase }.map { it.text }
        // Added themes write their words as (Turkish, English) pairs; classic ones start with the English words.
        val pair = theme.pairs.firstOrNull { it.size > 1 }?.let { it[1] to it[0] }
        val sample = pair ?: phrases.firstOrNull()?.let { first -> first to (phrases.firstOrNull { word -> word.any { it in "çğıöşü" } } ?: first) }
        Entry(theme, words, sample, searchText(readableId(theme.id), words.map { it.text }))
    }

    fun themes(custom: Customization): List<LibraryTheme> {
        val keywords = custom.keywords.groupBy({ it.theme }, { it.phrase })
        val off = custom.disabledWords.groupBy { it.theme }
        val own = custom.themes.map { theme ->
            val words = keywords[theme.id].orEmpty()
            LibraryTheme(
                theme.id, theme.name, OWN, theme.style, theme.particles, custom.changes[theme.id]?.disabled != true, false,
                emptyList(), emptySet(), words, null, searchText(theme.name, words),
            )
        }
        return own + entries.map { entry ->
            val id = entry.theme.id
            val change = custom.changes[id]
            val words = keywords[id].orEmpty()
            val without = off[id].orEmpty().filterTo(HashSet()) { it in entry.words }
            LibraryTheme(
                id, readableId(id), entry.theme.group, change?.style ?: entry.theme.style, change?.particles ?: entry.theme.particles,
                change?.disabled != true, change != null || words.isNotEmpty() || without.isNotEmpty(), entry.words, without, words, entry.sample,
                if (words.isEmpty()) entry.search else entry.search + words.joinToString("") { "\n" + normalize(it) },
            )
        }
    }
}

/** What became of saving or reading a backup. */
enum class BackupResult { Exported, Imported, ExportFailed, ImportFailed, Newer }

private const val MAX_BACKUP_BYTES = 2 * 1024 * 1024

@HiltViewModel
class LibraryViewModel @Inject constructor(
    catalog: Lazy<ThemeCatalog>,
    private val library: LibraryRepository,
    private val emphasis: EmphasisSource,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val index by lazy { LibraryIndex(catalog.get()) }

    /** Null until they are read. */
    val themes: StateFlow<List<LibraryTheme>?> = library.customization
        .catch { emit(Customization()) }
        .map { index.themes(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val changes get() = emphasis.changes

    suspend fun find(text: String): PlainEmphasis = emphasis.plain(text)

    private fun change(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // A full disk, say: the page keeps showing what is stored.
            }
        }
    }

    fun setLook(theme: LibraryTheme, style: ThemeStyle = theme.style, particles: Boolean = theme.particles) = change {
        if (theme.own) library.saveTheme(UserTheme(theme.id, theme.name, style, particles))
        else library.setChange(theme.id, original(theme.id).let { ThemeChange(style.takeIf { s -> s != it.style }, particles.takeIf { p -> p != it.particles }, !theme.enabled) })
    }

    private suspend fun original(id: String) = withContext(Dispatchers.Default) { index.themes(Customization()).first { it.id == id } }

    fun setEnabled(theme: LibraryTheme, enabled: Boolean) = change {
        if (theme.own) library.setChange(theme.id, ThemeChange(disabled = !enabled))
        else {
            val original = original(theme.id)
            library.setChange(theme.id, ThemeChange(theme.style.takeIf { it != original.style }, theme.particles.takeIf { it != original.particles }, !enabled))
        }
    }

    fun rename(theme: LibraryTheme, name: String) = change { if (name.isNotBlank()) library.saveTheme(UserTheme(theme.id, name.trim(), theme.style, theme.particles)) }
    fun setWord(word: BuiltinWord, enabled: Boolean) = change { library.setWord(word, enabled) }
    fun removeKeyword(phrase: String) = change { library.removeKeyword(phrase) }
    fun reset(theme: LibraryTheme) = change { library.reset(theme.id) }
    fun resetAll() = change { library.resetAll() }

    /** False when there is no letter in [phrase]. */
    fun addKeyword(theme: LibraryTheme, phrase: String): Boolean {
        if (ownWordKey(phrase).isEmpty()) return false
        change { library.addKeyword(theme.id, phrase) }
        return true
    }

    /** The other theme that the user gave [phrase] to. */
    fun ownerOf(phrase: String, except: LibraryTheme): LibraryTheme? {
        val key = ownWordKey(phrase)
        return themes.value.orEmpty().firstOrNull { theme -> theme.id != except.id && theme.keywords.any { ownWordKey(it) == key } }
    }

    /** Makes a theme and gives its id once it is stored. */
    fun create(name: String, onCreated: (String) -> Unit) = change {
        val theme = UserTheme(USER_THEME_PREFIX + UUID.randomUUID(), name.trim(), NewThemeStyle)
        library.saveTheme(theme)
        onCreated(theme.id)
    }

    fun export(uri: Uri, onDone: (BackupResult) -> Unit) = backup(onDone, BackupResult.ExportFailed) {
        val text = library.export()
        (context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No stream")).use { it.write(text.toByteArray()) }
        BackupResult.Exported
    }

    fun import(uri: Uri, onDone: (BackupResult) -> Unit) = backup(onDone, BackupResult.ImportFailed) {
        val bytes = (context.contentResolver.openInputStream(uri) ?: throw IOException("No stream")).use { input ->
            val read = java.io.ByteArrayOutputStream()
            val part = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(part)
                if (count < 0) break
                read.write(part, 0, count)
                if (read.size() > MAX_BACKUP_BYTES) throw IOException("Too large")
            }
            read.toByteArray()
        }
        library.import(bytes.decodeToString())
        BackupResult.Imported
    }

    private fun backup(onDone: (BackupResult) -> Unit, failure: BackupResult, action: suspend () -> BackupResult) {
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { action() }
            } catch (error: CancellationException) {
                throw error
            } catch (_: NewerBackupException) {
                BackupResult.Newer
            } catch (_: Exception) {
                failure
            }
            onDone(result)
        }
    }
}

private val NewThemeStyle = ThemeStyle(listOf("#efe4ff", "#a56bff"), listOf("✦", "✧"), -1)
