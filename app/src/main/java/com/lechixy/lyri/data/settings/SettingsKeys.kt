package com.lechixy.lyri.data.settings

import com.lechixy.lyri.data.reminder.ReminderMode
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.lechixy.lyri.util.LanguageUtils

/** A stored setting that a component in `components/settings` can show and change by itself, as in Kicker. */
data class SettingKey<T>(
    val key: Preferences.Key<T>,
    val defaultValue: T,
    val defaultProvider: (() -> T)? = null,
    /** Whether a settings backup keeps it; not for what only this install knows. */
    val isExportable: Boolean = true,
    /** Whether the device decides until the user does, so that a backup leaves it out while nothing is stored. */
    val adaptive: Boolean = false,
    /** Refuses values that make no sense, which a changed backup file may have. */
    val validator: ((T) -> Boolean)? = null,
)

/** The value while nothing is stored, which may depend on the device. */
internal val <T> SettingKey<T>.resolvedDefault: T get() = defaultProvider?.invoke() ?: defaultValue

private val languageCode = Regex("[a-z]{2,3}")

private inline fun <reified E : Enum<E>> nameOf(): (String) -> Boolean = { name -> enumValues<E>().any { it.name == name } }

/** A new key belongs in [ALL_KEYS] as well, or backups miss it. */
object SettingsKeys {
    val IS_FIRST_RUN = SettingKey(booleanPreferencesKey("is_first_run"), true, isExportable = false)
    val LAST_USED_VERSION = SettingKey(stringPreferencesKey("last_used_version"), "", isExportable = false)
    /** On how many different days the app was opened, counted until it has asked for a star on GitHub. */
    val STAR_DAYS = SettingKey(intPreferencesKey("star_days"), 0, isExportable = false)
    /** The last counted day, in days since 1970. */
    val STAR_LAST_DAY = SettingKey(intPreferencesKey("star_last_day"), 0, isExportable = false)
    val STAR_ASKED = SettingKey(booleanPreferencesKey("star_asked"), false, isExportable = false)
    val ONBOARDING_DONE = SettingKey(booleanPreferencesKey("onboarding_done"), false, isExportable = false)

    /** A copy of the language that the system keeps for the app, so that a backup has it; see [com.lechixy.lyri.util.LanguageUtils]. */
    val APP_LANGUAGE = SettingKey(stringPreferencesKey("app_language"), LanguageUtils.SYSTEM)

    /** On unless turned off; see [com.lechixy.lyri.data.diagnostics.CrashReports]. */
    val CRASH_REPORTS = SettingKey(booleanPreferencesKey("crash_reports"), true)

    /** The packages of the music apps to follow; empty means every one. */
    val ALLOWED_PACKAGES = SettingKey(stringSetPreferencesKey("allowed_packages"), emptySet())

    /** The name of a [ThemeMode]. */
    val THEME_MODE = SettingKey(stringPreferencesKey("theme_mode"), ThemeMode.System.name, validator = nameOf<ThemeMode>())
    val DYNAMIC_COLOR = SettingKey(booleanPreferencesKey("dynamic_color"), false)

    val PARTICLES = SettingKey(booleanPreferencesKey("lyric_particles"), true)
    val STAR_SYNC = SettingKey(booleanPreferencesKey("lyric_star_sync"), true)
    /** Whether rain, sparks or snow show behind a song whose words keep coming back to them. */
    val SONG_MOOD = SettingKey(booleanPreferencesKey("song_mood"), true)
    /** The name of a [WeatherLook]: how that rain and snow are drawn. */
    val WEATHER_LOOK = SettingKey(stringPreferencesKey("weather_look"), WeatherLook.Automatic.name, validator = nameOf<WeatherLook>())
    /** How much of it there is, in percent. */
    val WEATHER_AMOUNT = SettingKey(intPreferencesKey("weather_amount"), 100, validator = { it in WEATHER_RANGE })
    /** Whether snow settles on the cover and rain runs down it. */
    val WEATHER_COVER = SettingKey(booleanPreferencesKey("weather_cover"), true)
    val WEATHER_FROST = SettingKey(intPreferencesKey("weather_frost_amount"), 35, validator = { it in FROST_RANGE })
    val WEATHER_LIGHTNING = SettingKey(booleanPreferencesKey("weather_lightning"), true)
    val WEATHER_SLOW = SettingKey(booleanPreferencesKey("weather_slow"), false, isExportable = false)
    /** Whether themed words are felt as they are sung. */
    val WORD_HAPTICS = SettingKey(booleanPreferencesKey("word_haptics"), false)
    val SONG_INFO = SettingKey(booleanPreferencesKey("song_info"), true)

    /** Whether the song's details show in full screen as well. */
    val FULLSCREEN_INFO = SettingKey(booleanPreferencesKey("fullscreen_info"), false)

    /** The name of a [CoverStyle]. */
    val COVER_STYLE = SettingKey(stringPreferencesKey("cover_style"), CoverStyle.Cover.name, validator = nameOf<CoverStyle>())

    /** Whether the song's time left shows in place of its length, and whether the digits of its times roll as they change. */
    val TIME_LEFT = SettingKey(booleanPreferencesKey("time_left"), false)
    val ROLLING_DIGITS = SettingKey(booleanPreferencesKey("rolling_digits"), true)

    /** The name of a [SongIntro]. */
    val SONG_INTRO = SettingKey(stringPreferencesKey("song_intro"), SongIntro.Automatic.name, validator = nameOf<SongIntro>())

    /** The names of an [EdgeLight] and an [EdgeLightColor]. */
    val EDGE_LIGHT = SettingKey(stringPreferencesKey("edge_light"), EdgeLight.Blurred.name, validator = nameOf<EdgeLight>())
    val EDGE_LIGHT_COLOR = SettingKey(stringPreferencesKey("edge_light_color"), EdgeLightColor.Album.name, validator = nameOf<EdgeLightColor>())

    /** How strong the edge light is and how far it reaches, in percent of the most. */
    val EDGE_LIGHT_STRENGTH = SettingKey(intPreferencesKey("edge_light_strength"), 60, validator = { it in EDGE_LIGHT_RANGE })
    val EDGE_LIGHT_SIZE = SettingKey(intPreferencesKey("edge_light_size"), 60, validator = { it in EDGE_LIGHT_RANGE })

    /** The name of a [LyricTextSize]. */
    val TEXT_SIZE = SettingKey(stringPreferencesKey("lyric_text_size"), LyricTextSize.Normal.name, validator = nameOf<LyricTextSize>())

    /** The names of the lyrics providers in the user's order, and of those not to ask; see [com.lechixy.lyri.data.lyrics.LyricsPreferences]. */
    val LYRICS_ORDER = SettingKey(stringPreferencesKey("lyrics_order"), "")
    val LYRICS_OFF = SettingKey(stringPreferencesKey("lyrics_off"), "")
    val LYRICS_WORDS_FIRST = SettingKey(booleanPreferencesKey("lyrics_words_first"), true)

    /** Whether lyrics in other scripts show how they are read, and the names of the [com.lechixy.lyri.data.romanize.WritingSystem]s it is for. */
    val ROMANIZE = SettingKey(booleanPreferencesKey("lyrics_romanize"), true)
    val ROMANIZE_SCRIPTS = SettingKey(stringPreferencesKey("lyrics_romanize_scripts"), "Japanese,Chinese,Korean")
    /** Whether a romanization fills with the words as they are sung, as the lyrics do. */
    val ROMANIZE_FILL = SettingKey(booleanPreferencesKey("lyrics_romanize_fill"), true)

    /** Whether lyrics in another language show what they mean. Off at first: it downloads the languages and tells Google that it is used. */
    val TRANSLATE = SettingKey(booleanPreferencesKey("lyrics_translate"), false)

    /** The language that lyrics are translated into, such as "tr"; empty for that of the app. */
    val TRANSLATE_TO = SettingKey(stringPreferencesKey("lyrics_translate_to"), "", validator = { it.isEmpty() || languageCode.matches(it) })

    /** Until the user chooses, the device decides; a screen that shows it passes that as the default. */
    val TUNNEL = SettingKey(booleanPreferencesKey("lyric_tunnel"), false, adaptive = true)
    val TUNNEL_SLOW = SettingKey(booleanPreferencesKey("lyric_tunnel_slow"), false, isExportable = false)

    /** The packages of the music apps whose sound could not be recorded here. */
    val SILENT_PLAYERS = SettingKey(stringSetPreferencesKey("silent_players"), emptySet(), isExportable = false)

    /** The name of a [ReminderMode]: when the lyrics of a playing song are offered in a notification. */
    val SONG_REMINDER = SettingKey(stringPreferencesKey("song_reminder"), ReminderMode.Session.name, validator = nameOf<ReminderMode>())

    /** Whether the passenger is offered large lyrics while the phone is connected to a car. */
    val PASSENGER = SettingKey(booleanPreferencesKey("passenger"), true)

    /** Whether leaving the app while a song plays keeps its lyrics in a small window. */
    val PIP = SettingKey(booleanPreferencesKey("pip"), false)

    /** Whether the lyrics float over other apps; it also takes the system's permission. */
    val OVERLAY = SettingKey(booleanPreferencesKey("overlay"), false)
    /** The name of an [OverlaySize]. */
    val OVERLAY_SIZE = SettingKey(stringPreferencesKey("overlay_size"), OverlaySize.Medium.name, validator = nameOf<OverlaySize>())
    /** How solid the card behind the words is, in percent. */
    val OVERLAY_OPACITY = SettingKey(intPreferencesKey("overlay_opacity"), 70, validator = { it in 0..100 })
    val OVERLAY_NEXT_LINE = SettingKey(booleanPreferencesKey("overlay_next_line"), true)
    /** Whether touches go through the overlay to the app under it. */
    val OVERLAY_LOCKED = SettingKey(booleanPreferencesKey("overlay_locked"), false)
    /** Where the user left the overlay: at which side, and how far down as a share of the free height. */
    val OVERLAY_RIGHT = SettingKey(booleanPreferencesKey("overlay_right"), true)
    val OVERLAY_DOWN = SettingKey(floatPreferencesKey("overlay_down"), 0.12f, validator = { it in 0f..1f })

    /** The name of a [TunnelBackdrop]. */
    val TUNNEL_BACKDROP = SettingKey(stringPreferencesKey("lyric_tunnel_backdrop"), TunnelBackdrop.Album.name, validator = nameOf<TunnelBackdrop>())
    /** The name of a [TunnelWords]. */
    val TUNNEL_WORDS = SettingKey(stringPreferencesKey("lyric_tunnel_words"), TunnelWords.Flying.name, validator = nameOf<TunnelWords>())

    val ALL_KEYS: List<SettingKey<*>> by lazy {
        listOf(
            IS_FIRST_RUN, LAST_USED_VERSION, STAR_DAYS, STAR_LAST_DAY, STAR_ASKED, ONBOARDING_DONE, APP_LANGUAGE, CRASH_REPORTS, ALLOWED_PACKAGES, THEME_MODE, DYNAMIC_COLOR, PARTICLES, STAR_SYNC, SONG_INFO,
            SONG_INTRO, LYRICS_ORDER, LYRICS_OFF, LYRICS_WORDS_FIRST, ROMANIZE, ROMANIZE_SCRIPTS, ROMANIZE_FILL, TRANSLATE, TRANSLATE_TO, TUNNEL, TUNNEL_SLOW, PIP, OVERLAY, OVERLAY_SIZE,
            OVERLAY_OPACITY, OVERLAY_NEXT_LINE, OVERLAY_LOCKED, OVERLAY_RIGHT, OVERLAY_DOWN, TUNNEL_BACKDROP, TUNNEL_WORDS,
            EDGE_LIGHT, EDGE_LIGHT_COLOR, TEXT_SIZE, SONG_MOOD, WEATHER_LOOK, WEATHER_AMOUNT, WEATHER_COVER, WEATHER_FROST, WEATHER_LIGHTNING, WEATHER_SLOW, WORD_HAPTICS, EDGE_LIGHT_STRENGTH, EDGE_LIGHT_SIZE, TIME_LEFT, ROLLING_DIGITS, FULLSCREEN_INFO, COVER_STYLE, SILENT_PLAYERS, SONG_REMINDER, PASSENGER,
        )
    }
}

val LocalSettingsRepository = staticCompositionLocalOf<SettingsRepository> { error("No SettingsRepository provided") }
