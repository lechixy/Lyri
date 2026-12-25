package com.lechixy.lyri.data.settings

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

/** A stored setting that a component in `components/settings` can show and change by itself, as in Kicker. */
data class SettingKey<T>(val key: Preferences.Key<T>, val defaultValue: T, val defaultProvider: (() -> T)? = null)

/** The value while nothing is stored, which may depend on the device. */
internal val <T> SettingKey<T>.resolvedDefault: T get() = defaultProvider?.invoke() ?: defaultValue

object SettingsKeys {
    val IS_FIRST_RUN = SettingKey(booleanPreferencesKey("is_first_run"), true)
    val LAST_USED_VERSION = SettingKey(stringPreferencesKey("last_used_version"), "")
    val ONBOARDING_DONE = SettingKey(booleanPreferencesKey("onboarding_done"), false)

    /** The name of a [ThemeMode]. */
    val THEME_MODE = SettingKey(stringPreferencesKey("theme_mode"), ThemeMode.System.name)
    val DYNAMIC_COLOR = SettingKey(booleanPreferencesKey("dynamic_color"), true)

    val PARTICLES = SettingKey(booleanPreferencesKey("lyric_particles"), true)
    val STAR_SYNC = SettingKey(booleanPreferencesKey("lyric_star_sync"), true)
    val SONG_INFO = SettingKey(booleanPreferencesKey("song_info"), true)

    /** The name of a [SongIntro]. */
    val SONG_INTRO = SettingKey(stringPreferencesKey("song_intro"), SongIntro.Automatic.name)

    /** The names of the lyrics providers in the user's order, and of those not to ask; see [com.lechixy.lyri.data.lyrics.LyricsPreferences]. */
    val LYRICS_ORDER = SettingKey(stringPreferencesKey("lyrics_order"), "")
    val LYRICS_OFF = SettingKey(stringPreferencesKey("lyrics_off"), "")
    val LYRICS_WORDS_FIRST = SettingKey(booleanPreferencesKey("lyrics_words_first"), true)

    /** Whether lyrics in other scripts show how they are read, and the names of the [com.lechixy.lyri.data.romanize.WritingSystem]s it is for. */
    val ROMANIZE = SettingKey(booleanPreferencesKey("lyrics_romanize"), true)
    val ROMANIZE_SCRIPTS = SettingKey(stringPreferencesKey("lyrics_romanize_scripts"), "Japanese,Chinese,Korean")

    /** Until the user chooses, the device decides; a screen that shows it passes that as the default. */
    val TUNNEL = SettingKey(booleanPreferencesKey("lyric_tunnel"), false)
    val TUNNEL_SLOW = SettingKey(booleanPreferencesKey("lyric_tunnel_slow"), false)

    /** Whether leaving the app while a song plays keeps its lyrics in a small window. */
    val PIP = SettingKey(booleanPreferencesKey("pip"), true)

    /** Whether the lyrics float over other apps; it also takes the system's permission. */
    val OVERLAY = SettingKey(booleanPreferencesKey("overlay"), false)
    /** The name of an [OverlaySize]. */
    val OVERLAY_SIZE = SettingKey(stringPreferencesKey("overlay_size"), OverlaySize.Medium.name)
    /** How solid the card behind the words is, in percent. */
    val OVERLAY_OPACITY = SettingKey(intPreferencesKey("overlay_opacity"), 70)
    val OVERLAY_NEXT_LINE = SettingKey(booleanPreferencesKey("overlay_next_line"), true)
    /** Whether touches go through the overlay to the app under it. */
    val OVERLAY_LOCKED = SettingKey(booleanPreferencesKey("overlay_locked"), false)
    /** Where the user left the overlay: at which side, and how far down as a share of the free height. */
    val OVERLAY_RIGHT = SettingKey(booleanPreferencesKey("overlay_right"), true)
    val OVERLAY_DOWN = SettingKey(floatPreferencesKey("overlay_down"), 0.12f)

    /** The name of a [TunnelBackdrop]. */
    val TUNNEL_BACKDROP = SettingKey(stringPreferencesKey("lyric_tunnel_backdrop"), TunnelBackdrop.Album.name)
}

val LocalSettingsRepository = staticCompositionLocalOf<SettingsRepository> { error("No SettingsRepository provided") }
