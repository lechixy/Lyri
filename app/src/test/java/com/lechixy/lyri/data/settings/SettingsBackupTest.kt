package com.lechixy.lyri.data.settings

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.lechixy.lyri.data.favorites.FavoriteLine
import com.lechixy.lyri.data.library.Customization
import com.lechixy.lyri.data.library.UserKeyword
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.Lyrics
import com.lechixy.lyri.data.lyrics.SavedSong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupTest {
    private val library = Customization(keywords = listOf(UserKeyword("love", "canım")))
    private val songs = listOf(SavedSong("es|mustafa ceceli|", -250, 7, Lyrics.Timed(listOf(LyricLine("a", 0, 9)))))

    private val favorites = listOf(FavoriteLine("T", "A", "bir\niki", 5, 1, 2, 3))

    private fun encode(preferences: Preferences) = SettingsBackup.encode(preferences, library, songs, favorites, "test")
    private fun settings(text: String) = Json.parseToJsonElement(text).jsonObject.getValue("settings").jsonObject

    @Test fun everythingComesBack() {
        val kept = mutablePreferencesOf(
            SettingsKeys.THEME_MODE.key to "Amoled", SettingsKeys.TUNNEL.key to true, SettingsKeys.OVERLAY_OPACITY.key to 40, SettingsKeys.OVERLAY_DOWN.key to 0.5f,
            SettingsKeys.ALLOWED_PACKAGES.key to setOf("b", "a"), SettingsKeys.LYRICS_ORDER.key to "Lrclib,Unison,LrcRed", SettingsKeys.APP_LANGUAGE.key to "tr",
        )
        val backup = SettingsBackup.decode(encode(kept))
        val fresh = mutablePreferencesOf()
        backup.writeTo(fresh)
        kept.asMap().forEach { (key, value) -> assertEquals(key.name, value, fresh.asMap()[key]) }
        assertEquals(library, backup.library)
        assertEquals(songs, backup.songs)
        assertEquals(favorites, backup.favorites)
    }

    /** What belongs to this install stays out, and what the device decides does until the user has. */
    @Test fun onlyWhatIsWorthKeepingIsInIt() {
        val stored = mutablePreferencesOf(SettingsKeys.ONBOARDING_DONE.key to true, SettingsKeys.LAST_USED_VERSION.key to "1", SettingsKeys.TUNNEL_SLOW.key to true)
        val names = settings(encode(stored)).keys
        assertEquals(SettingsKeys.ALL_KEYS.filter { it.isExportable && !it.adaptive }.map { it.key.name }.toSet(), names)
        listOf("is_first_run", "onboarding_done", "last_used_version", "lyric_tunnel_slow", "lyric_tunnel").forEach { assertFalse(it, it in names) }
    }

    @Test fun everyKeyIsListed() {
        val declared = SettingsKeys::class.java.declaredMethods.filter { it.returnType == SettingKey::class.java && it.parameterCount == 0 }.map { it.invoke(SettingsKeys) }
        assertTrue(declared.size > 20)
        assertEquals(declared.toSet(), SettingsKeys.ALL_KEYS.toSet())
    }

    private fun write(settings: String) = SettingsBackup.decode("""{"version":1,"settings":$settings}""").writeTo(mutablePreferencesOf())

    @Test fun valuesThatMakeNoSenseAreRefused() {
        listOf("""{"theme_mode":"Pink"}""", """{"theme_mode":1}""", """{"overlay_opacity":101}""", """{"overlay_opacity":"70"}""", """{"pip":"true"}""", """{"allowed_packages":[1]}""", """{"overlay_down":2}""", """{"pip":{}}""")
            .forEach { assertThrows(it, IllegalArgumentException::class.java) { write(it) } }
        write("""{"theme_mode":"Dark","unknown_setting":5}""")
    }

    @Test fun otherFilesAreRefused() {
        listOf("""{"version":2,"settings":{}}""", """{"settings":{"pip":true}}""").forEach { assertThrows(UnsupportedBackupVersion::class.java) { SettingsBackup.decode(it) } }
        listOf("[]", "{", """{"version":1}""", """{"version":1,"settings":[]}""", """{"version":1,"settings":{"x":1}}""").forEach { assertThrows(it, IllegalArgumentException::class.java) { SettingsBackup.decode(it) } }
    }

    /** The file that the library page exports is a backup too. */
    @Test fun aLibraryFileIsTaken() {
        val backup = SettingsBackup.decode("\uFEFF" + """{"version":1,"library":{"keywords":[{"theme":"love","phrase":"canım"}]}}""")
        assertEquals(library, backup.library)
    }
}
