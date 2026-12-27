package com.lechixy.lyri.data.settings

import java.time.LocalDate
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.lechixy.lyri.data.lyrics.LyricsPreferences
import com.lechixy.lyri.data.lyrics.LyricsProviderId
import com.lechixy.lyri.data.romanize.WritingSystem
import java.util.Locale
import com.lechixy.lyri.util.LanguageUtils
import com.lechixy.lyri.data.releases.normalizeVersion
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** [Amoled] is the dark theme with true-black surfaces, as in Kicker. */
enum class ThemeMode { System, Light, Dark, Amoled }

/** What fills the tunnel view behind the words: the blurred cover, a wash of its colours, or black. */
enum class TunnelBackdrop { Album, Tint, Amoled }

/** How words come in the tunnel view: flying past one by one, or building up the whole line in the middle. */
enum class TunnelWords { Flying, Lines }

/** The light at the edges of Now Playing: soft and strongest in the corners, a thin line, one that rises and falls, or none. */
enum class EdgeLight { Blurred, Stripe, Wave, Off }

enum class EdgeLightColor { Album, White }

/** What the edge light's strength and size may be, in percent. */
val EDGE_LIGHT_RANGE = 10..100

/** All that can be chosen about the edge light. */
data class EdgeLightLook(val style: EdgeLight, val color: EdgeLightColor, val strength: Int, val size: Int)

/** How large the lyrics are, as a share of the size that suits the window. */
enum class LyricTextSize(val scale: Float) { Small(0.82f), Normal(1f), Large(1.22f), ExtraLarge(1.5f) }

/** How wide the floating lyrics are. */
enum class OverlaySize(val widthDp: Int) { Small(240), Medium(320), Large(420) }

/** How rain and snow are drawn: as suits the device, with water and ice as they are, or as simple shapes. */
enum class WeatherLook { Automatic, Realistic, Simple }

/** How much rain and snow there may be, in percent of the usual. */
val WEATHER_RANGE = 25..200

/** How far frost may grow while it snows, in percent; none at 0. */
val FROST_RANGE = 0..100

/** What the cover of the song is: a picture, the label of a record, or a record that is printed all over with it. */
enum class CoverStyle { Cover, Vinyl, PictureDisc }

/** [allowedPackages] null means every music app may drive the lyrics. */
/** How the next song introduces itself: as suits the window, with its details and controls, as a small card, or not at all. */
enum class SongIntro { Automatic, Details, Card, Off }

data class LyriSettings(
    val allowedPackages: Set<String>? = null,
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = false,
    val onboardingDone: Boolean = false,
    /** Symbols and motion around highlighted lyric words; colours stay either way. */
    val particles: Boolean = true,
    /** Whether lyrics open in the tunnel view; null until the user chooses, when the device decides. */
    val tunnel: Boolean? = null,
    /** Set when the automatic tunnel view ran too slowly here, so lyrics open as a list from then on. */
    val tunnelSlow: Boolean = false,
    val tunnelBackdrop: TunnelBackdrop = TunnelBackdrop.Album,
    val tunnelWords: TunnelWords = TunnelWords.Flying,
    /** Whether the stars behind the lyrics fly at the pace of the words. */
    val starSync: Boolean = true,
    /** Whether rain, sparks or snow show behind a song whose words keep coming back to them. */
    val songMood: Boolean = true,
    val weatherLook: WeatherLook = WeatherLook.Automatic,
    /** How much realistic rain and snow there is, in percent; whether it is on the cover too; and whether snow brings frost. */
    val weatherAmount: Int = 100,
    val weatherCover: Boolean = true,
    val weatherFrost: Int = 35,
    /** Whether lightning far away lights up the rain now and then. */
    val weatherLightning: Boolean = true,
    /** Set when realistic weather that the device had chosen ran too slowly here, so that it is simple from then on. */
    val weatherSlow: Boolean = false,
    /** Whether each line shows what it means in the app's language. */
    val translate: Boolean = false,
    /** Whether a romanization fills with the words as they are sung. */
    val romanizedFill: Boolean = true,
    /** Whether themed words are felt as they are sung. */
    val wordHaptics: Boolean = false,
    /** Whether the cover, title and progress show beside the lyrics. */
    val songInfo: Boolean = true,
    /** The same in full screen, which is remembered on its own. */
    val fullscreenInfo: Boolean = false,
    val coverStyle: CoverStyle = CoverStyle.Cover,
    /** Whether the time left shows in place of the song's length. */
    val timeLeft: Boolean = false,
    /** Whether the digits of the song's times roll as they change. */
    val rollingDigits: Boolean = true,
    /** What shows for a moment when the next song starts while its details are hidden. */
    val songIntro: SongIntro = SongIntro.Automatic,
    val edgeLight: EdgeLight = EdgeLight.Blurred,
    val edgeLightColor: EdgeLightColor = EdgeLightColor.Album,
    /** How strong the edge light is and how far it reaches, in percent of the most. */
    val edgeLightStrength: Int = 60,
    val edgeLightSize: Int = 60,
    val textSize: LyricTextSize = LyricTextSize.Normal,
    /** The music apps that did not let their sound be recorded. */
    val silentPlayers: Set<String> = emptySet(),
)

val LyriSettings.edgeLightLook get() = EdgeLightLook(edgeLight, edgeLightColor, edgeLightStrength, edgeLightSize)

@Singleton
class SettingsRepository @Inject constructor(private val store: DataStore<Preferences>) {
    /** Settings that cannot be read at the moment count as not set, so the app still opens. */
    private val stored: Flow<Preferences> = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    val settings: Flow<LyriSettings> = stored.map(::read)

    private fun read(preferences: Preferences) =
        LyriSettings(
            allowedPackages = preferences[SettingsKeys.ALLOWED_PACKAGES.key]?.takeIf { it.isNotEmpty() },
            themeMode = preferences[SettingsKeys.THEME_MODE.key]?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.System,
            dynamicColor = preferences[SettingsKeys.DYNAMIC_COLOR.key] ?: false,
            onboardingDone = preferences[SettingsKeys.ONBOARDING_DONE.key] ?: false,
            particles = preferences[SettingsKeys.PARTICLES.key] ?: true,
            tunnel = preferences[SettingsKeys.TUNNEL.key],
            tunnelSlow = preferences[SettingsKeys.TUNNEL_SLOW.key] ?: false,
            tunnelBackdrop = preferences[SettingsKeys.TUNNEL_BACKDROP.key]?.let { name -> TunnelBackdrop.entries.firstOrNull { it.name == name } } ?: TunnelBackdrop.Album,
            tunnelWords = preferences[SettingsKeys.TUNNEL_WORDS.key]?.let { name -> TunnelWords.entries.firstOrNull { it.name == name } } ?: TunnelWords.Flying,
            starSync = preferences[SettingsKeys.STAR_SYNC.key] ?: true,
            songMood = preferences[SettingsKeys.SONG_MOOD.key] ?: true,
            weatherLook = preferences[SettingsKeys.WEATHER_LOOK.key]?.let { name -> WeatherLook.entries.firstOrNull { it.name == name } } ?: WeatherLook.Automatic,
            weatherAmount = preferences[SettingsKeys.WEATHER_AMOUNT.key]?.takeIf { it in WEATHER_RANGE } ?: 100,
            weatherCover = preferences[SettingsKeys.WEATHER_COVER.key] ?: true,
            weatherFrost = preferences[SettingsKeys.WEATHER_FROST.key]?.takeIf { it in FROST_RANGE } ?: 35,
            weatherLightning = preferences[SettingsKeys.WEATHER_LIGHTNING.key] ?: true,
            weatherSlow = preferences[SettingsKeys.WEATHER_SLOW.key] ?: false,
            translate = preferences[SettingsKeys.TRANSLATE.key] ?: false,
            romanizedFill = preferences[SettingsKeys.ROMANIZE_FILL.key] ?: true,
            wordHaptics = preferences[SettingsKeys.WORD_HAPTICS.key] ?: false,
            songInfo = preferences[SettingsKeys.SONG_INFO.key] ?: true,
            fullscreenInfo = preferences[SettingsKeys.FULLSCREEN_INFO.key] ?: false,
            coverStyle = preferences[SettingsKeys.COVER_STYLE.key]?.let { name -> CoverStyle.entries.firstOrNull { it.name == name } } ?: CoverStyle.Cover,
            timeLeft = preferences[SettingsKeys.TIME_LEFT.key] ?: false,
            rollingDigits = preferences[SettingsKeys.ROLLING_DIGITS.key] ?: true,
            songIntro = preferences[SettingsKeys.SONG_INTRO.key]?.let { name -> SongIntro.entries.firstOrNull { it.name == name } } ?: SongIntro.Automatic,
            edgeLight = preferences[SettingsKeys.EDGE_LIGHT.key]?.let { name -> EdgeLight.entries.firstOrNull { it.name == name } } ?: EdgeLight.Blurred,
            edgeLightColor = preferences[SettingsKeys.EDGE_LIGHT_COLOR.key]?.let { name -> EdgeLightColor.entries.firstOrNull { it.name == name } } ?: EdgeLightColor.Album,
            edgeLightStrength = preferences[SettingsKeys.EDGE_LIGHT_STRENGTH.key]?.takeIf { it in EDGE_LIGHT_RANGE } ?: 60,
            edgeLightSize = preferences[SettingsKeys.EDGE_LIGHT_SIZE.key]?.takeIf { it in EDGE_LIGHT_RANGE } ?: 60,
            textSize = preferences[SettingsKeys.TEXT_SIZE.key]?.let { name -> LyricTextSize.entries.firstOrNull { it.name == name } } ?: LyricTextSize.Normal,
            silentPlayers = preferences[SettingsKeys.SILENT_PLAYERS.key].orEmpty(),
        )

    /** Changes what [transform] changes, in one step with reading it; what it leaves alone stays as it is, unset as well. */
    suspend fun update(transform: (LyriSettings) -> LyriSettings) {
        store.edit { preferences ->
            val now = read(preferences)
            val next = transform(now)
            fun <T> put(setting: SettingKey<T>, value: (LyriSettings) -> T?) {
                val wanted = value(next)
                if (wanted == value(now)) return
                if (wanted == null) preferences.remove(setting.key) else preferences.setSetting(setting, wanted)
            }
            put(SettingsKeys.ALLOWED_PACKAGES) { settings -> settings.allowedPackages?.takeIf { it.isNotEmpty() } }
            put(SettingsKeys.THEME_MODE) { it.themeMode.name }
            put(SettingsKeys.DYNAMIC_COLOR) { it.dynamicColor }
            put(SettingsKeys.ONBOARDING_DONE) { it.onboardingDone }
            put(SettingsKeys.PARTICLES) { it.particles }
            put(SettingsKeys.TUNNEL) { it.tunnel }
            put(SettingsKeys.TUNNEL_SLOW) { it.tunnelSlow }
            put(SettingsKeys.TUNNEL_BACKDROP) { it.tunnelBackdrop.name }
            put(SettingsKeys.TUNNEL_WORDS) { it.tunnelWords.name }
            put(SettingsKeys.STAR_SYNC) { it.starSync }
            put(SettingsKeys.SONG_MOOD) { it.songMood }
            put(SettingsKeys.WEATHER_LOOK) { it.weatherLook.name }
            put(SettingsKeys.WEATHER_AMOUNT) { it.weatherAmount }
            put(SettingsKeys.WEATHER_COVER) { it.weatherCover }
            put(SettingsKeys.WEATHER_FROST) { it.weatherFrost }
            put(SettingsKeys.WEATHER_LIGHTNING) { it.weatherLightning }
            put(SettingsKeys.WEATHER_SLOW) { it.weatherSlow }
            put(SettingsKeys.TRANSLATE) { it.translate }
            put(SettingsKeys.ROMANIZE_FILL) { it.romanizedFill }
            put(SettingsKeys.WORD_HAPTICS) { it.wordHaptics }
            put(SettingsKeys.SONG_INFO) { it.songInfo }
            put(SettingsKeys.FULLSCREEN_INFO) { it.fullscreenInfo }
            put(SettingsKeys.COVER_STYLE) { it.coverStyle.name }
            put(SettingsKeys.TIME_LEFT) { it.timeLeft }
            put(SettingsKeys.ROLLING_DIGITS) { it.rollingDigits }
            put(SettingsKeys.SONG_INTRO) { it.songIntro.name }
            put(SettingsKeys.EDGE_LIGHT) { it.edgeLight.name }
            put(SettingsKeys.EDGE_LIGHT_COLOR) { it.edgeLightColor.name }
            put(SettingsKeys.EDGE_LIGHT_STRENGTH) { it.edgeLightStrength }
            put(SettingsKeys.EDGE_LIGHT_SIZE) { it.edgeLightSize }
            put(SettingsKeys.TEXT_SIZE) { it.textSize.name }
            put(SettingsKeys.SILENT_PLAYERS) { it.silentPlayers }
        }
    }

    /** Everything stored, for the backup. Unlike the others it fails when the settings cannot be read, or a backup would lose them. */
    internal val snapshots: Flow<Preferences> get() = store.data
    internal suspend fun snapshot(): Preferences = snapshots.first()
    internal suspend fun editSettings(change: MutablePreferences.() -> Unit): Preferences = store.edit { it.change() }

    val lyricsPreferences: Flow<LyricsPreferences> = combine(get(SettingsKeys.LYRICS_ORDER), get(SettingsKeys.LYRICS_OFF), get(SettingsKeys.LYRICS_WORDS_FIRST), LyricsPreferences::of)
        .distinctUntilChanged()

    suspend fun setLyricsProviders(order: List<LyricsProviderId>, off: Set<LyricsProviderId>) {
        store.edit { preferences ->
            preferences[SettingsKeys.LYRICS_ORDER.key] = order.joinToString(",") { it.name }
            preferences[SettingsKeys.LYRICS_OFF.key] = off.joinToString(",") { it.name }
        }
    }

    /** The writing systems that lyrics show a romanization for; none while that is off. */
    val romanizedScripts: Flow<Set<WritingSystem>> = combine(get(SettingsKeys.ROMANIZE), get(SettingsKeys.ROMANIZE_SCRIPTS)) { on, names ->
        if (on) WritingSystem.of(names) else emptySet()
    }.distinctUntilChanged()

    /** The language, such as "tr", that lyrics are translated into; null while that is off. */
    val translationLanguage: Flow<String?> = combine(get(SettingsKeys.TRANSLATE), get(SettingsKeys.TRANSLATE_TO), get(SettingsKeys.APP_LANGUAGE)) { on, chosen, language ->
        if (!on) null else if (chosen.isNotEmpty()) chosen else if (language == LanguageUtils.SYSTEM) Locale.getDefault().language else language.substringBefore('-')
    }.distinctUntilChanged()

    fun <T> get(setting: SettingKey<T>): Flow<T> = stored.map { it[setting.key] ?: setting.resolvedDefault }.distinctUntilChanged()

    suspend fun <T> set(setting: SettingKey<T>, value: T) {
        store.edit { it.setSetting(setting, value) }
    }

    suspend fun <T> reset(setting: SettingKey<T>) {
        store.edit { it.remove(setting.key) }
    }

    /** Counts [today] as a day of use and says whether it is time to ask for a star, which happens once. */
    suspend fun recordDayForStar(today: LocalDate): Boolean {
        var ask = false
        store.edit { preferences ->
            if (preferences[SettingsKeys.STAR_ASKED.key] == true) return@edit
            val day = today.toEpochDay().toInt()
            var days = preferences[SettingsKeys.STAR_DAYS.key] ?: 0
            if (preferences[SettingsKeys.STAR_LAST_DAY.key] != day) {
                days++
                preferences[SettingsKeys.STAR_DAYS.key] = days
                preferences[SettingsKeys.STAR_LAST_DAY.key] = day
            }
            ask = days >= DAYS_BEFORE_STAR
        }
        return ask
    }

    /** Stores the running [version] and says whether it is new here, on the first start as well. */
    suspend fun recordStartupVersion(version: String): Boolean {
        var show = false
        store.edit { preferences ->
            val previous = preferences[SettingsKeys.LAST_USED_VERSION.key].orEmpty()
            show = preferences[SettingsKeys.IS_FIRST_RUN.key] != false || previous.isBlank() ||
                !normalizeVersion(previous).equals(normalizeVersion(version), ignoreCase = true)
            preferences[SettingsKeys.IS_FIRST_RUN.key] = false
            preferences[SettingsKeys.LAST_USED_VERSION.key] = version
        }
        return show
    }
}

/** Stores [value] unless the setting refuses it, and says whether it did. */
internal fun <T> MutablePreferences.setSetting(setting: SettingKey<T>, value: T): Boolean {
    if (setting.validator?.invoke(value) == false) return false
    this[setting.key] = value
    return true
}

/** Someone who comes back on this many days likes the app enough to be asked for a star. */
internal const val DAYS_BEFORE_STAR = 3
