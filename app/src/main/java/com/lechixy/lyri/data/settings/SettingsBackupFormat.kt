package com.lechixy.lyri.data.settings

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import com.lechixy.lyri.data.favorites.FavoriteLine
import com.lechixy.lyri.data.library.Customization
import com.lechixy.lyri.data.lyrics.SavedSong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull

/** A backup made for a version of the format that this app does not know. */
class UnsupportedBackupVersion : IllegalArgumentException("Unsupported settings backup version")

/** What a backup file holds: every setting worth keeping, the user's library, what they set for single songs, and their favourite lines. */
internal class SettingsBackup(
    private val settings: Map<SettingKey<*>, JsonElement>,
    val library: Customization?,
    val songs: List<SavedSong>,
    val favorites: List<FavoriteLine>,
) {
    /** Writes the backed up settings, or throws without a change when one of them makes no sense. */
    fun writeTo(preferences: MutablePreferences) = settings.forEach { (setting, value) -> preferences.write(setting, value) }

    private fun <T> MutablePreferences.write(setting: SettingKey<T>, value: JsonElement) {
        val single = value as? JsonPrimitive
        val decoded: Any? = when (setting.defaultValue) {
            is Boolean -> single?.takeUnless { it.isString }?.booleanOrNull
            is String -> single?.takeIf { it.isString }?.content
            is Int -> single?.takeUnless { it.isString }?.intOrNull
            is Float -> single?.takeUnless { it.isString }?.floatOrNull?.takeIf { it.isFinite() }
            is Set<*> -> (value as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }?.takeIf { null !in it }?.toSet()
            else -> null
        }
        @Suppress("UNCHECKED_CAST")
        require(decoded != null && setSetting(setting, decoded as T)) { "Invalid value for ${setting.key.name}" }
    }

    companion object {
        private const val FORMAT_VERSION = 1
        private val json = Json { ignoreUnknownKeys = true }
        private val exportable = SettingsKeys.ALL_KEYS.filter { it.isExportable }

        fun encode(preferences: Preferences, library: Customization, songs: List<SavedSong>, favorites: List<FavoriteLine>, edition: String): String {
            val values = exportable.filter { !it.adaptive || it.key in preferences }.associate { it.key.name to it.encode(preferences) }
            return json.encodeToString(
                JsonObject(mapOf(
                    "version" to JsonPrimitive(FORMAT_VERSION),
                    "edition" to JsonPrimitive(edition),
                    "settings" to JsonObject(values),
                    "library" to json.encodeToJsonElement(library),
                    "songs" to json.encodeToJsonElement(songs),
                    "favorites" to json.encodeToJsonElement(favorites),
                )),
            )
        }

        private fun <T> SettingKey<T>.encode(preferences: Preferences): JsonElement = when (val value = preferences[key] ?: resolvedDefault) {
            is Boolean -> JsonPrimitive(value)
            is Number -> JsonPrimitive(value)
            is String -> JsonPrimitive(value)
            is Set<*> -> JsonArray(value.map { it as String }.sorted().map(::JsonPrimitive))
            else -> error("Unsupported setting ${key.name}")
        }

        fun decode(text: String): SettingsBackup {
            val root = json.parseToJsonElement(text.removePrefix("\uFEFF")) as? JsonObject ?: throw IllegalArgumentException("Expected an object")
            val version = root["version"] as? JsonPrimitive
            if (version == null || version.isString || version.intOrNull != FORMAT_VERSION) throw UnsupportedBackupVersion()
            val values = root["settings"]?.let { it as? JsonObject ?: throw IllegalArgumentException("Unreadable settings") }.orEmpty()
            val settings = exportable.filter { it.key.name in values }.associateWith { values.getValue(it.key.name) }
            val library = root["library"]?.let { json.decodeFromJsonElement<Customization>(it) }
            val songs = root["songs"]?.let { json.decodeFromJsonElement<List<SavedSong>>(it) }
            val favorites = root["favorites"]?.let { json.decodeFromJsonElement<List<FavoriteLine>>(it) }
            require(settings.isNotEmpty() || library != null || songs != null || favorites != null) { "No recognized backup data" }
            return SettingsBackup(settings, library, songs.orEmpty(), favorites.orEmpty())
        }
    }
}
