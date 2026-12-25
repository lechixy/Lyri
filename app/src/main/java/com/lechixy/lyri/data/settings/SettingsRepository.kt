package com.lechixy.lyri.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.lechixy.lyri.data.lyrics.LyricsPreferences
import com.lechixy.lyri.data.lyrics.LyricsProviderId
import com.lechixy.lyri.data.romanize.WritingSystem
import com.lechixy.lyri.data.releases.normalizeVersion
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** [Amoled] is the dark theme with true-black surfaces, as in Kicker. */
enum class ThemeMode { System, Light, Dark, Amoled }

/** What fills the tunnel view behind the words: the blurred cover, a wash of its colours, or black. */
enum class TunnelBackdrop { Album, Tint, Amoled }

/** How wide the floating lyrics are. */
enum class OverlaySize(val widthDp: Int) { Small(240), Medium(320), Large(420) }

/** [allowedPackages] null means every music app may drive the lyrics. */
/** How the next song introduces itself: as suits the window, with its details and controls, as a small card, or not at all. */
enum class SongIntro { Automatic, Details, Card, Off }

data class LyriSettings(
    val allowedPackages: Set<String>? = null,
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val onboardingDone: Boolean = false,
    /** Symbols and motion around highlighted lyric words; colours stay either way. */
    val particles: Boolean = true,
    /** Whether lyrics open in the tunnel view; null until the user chooses, when the device decides. */
    val tunnel: Boolean? = null,
    /** Set when the automatic tunnel view ran too slowly here, so lyrics open as a list from then on. */
    val tunnelSlow: Boolean = false,
    val tunnelBackdrop: TunnelBackdrop = TunnelBackdrop.Album,
    /** Whether the stars behind the lyrics fly at the pace of the words. */
    val starSync: Boolean = true,
    /** Whether the cover, title and progress show beside the lyrics. */
    val songInfo: Boolean = true,
    /** What shows for a moment when the next song starts while its details are hidden. */
    val songIntro: SongIntro = SongIntro.Automatic,
)

@Singleton
class SettingsRepository @Inject constructor(private val store: DataStore<Preferences>) {
    val settings: Flow<LyriSettings> = store.data.map { preferences ->
        LyriSettings(
            allowedPackages = preferences[ALLOWED_PACKAGES]?.takeIf { it.isNotEmpty() },
            themeMode = preferences[SettingsKeys.THEME_MODE.key]?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.System,
            dynamicColor = preferences[SettingsKeys.DYNAMIC_COLOR.key] ?: true,
            onboardingDone = preferences[SettingsKeys.ONBOARDING_DONE.key] ?: false,
            particles = preferences[SettingsKeys.PARTICLES.key] ?: true,
            tunnel = preferences[SettingsKeys.TUNNEL.key],
            tunnelSlow = preferences[SettingsKeys.TUNNEL_SLOW.key] ?: false,
            tunnelBackdrop = preferences[SettingsKeys.TUNNEL_BACKDROP.key]?.let { name -> TunnelBackdrop.entries.firstOrNull { it.name == name } } ?: TunnelBackdrop.Album,
            starSync = preferences[SettingsKeys.STAR_SYNC.key] ?: true,
            songInfo = preferences[SettingsKeys.SONG_INFO.key] ?: true,
            songIntro = preferences[SettingsKeys.SONG_INTRO.key]?.let { name -> SongIntro.entries.firstOrNull { it.name == name } } ?: SongIntro.Automatic,
        )
    }

    suspend fun update(transform: (LyriSettings) -> LyriSettings) {
        val next = transform(settings.first())
        store.edit { preferences ->
            val allowed = next.allowedPackages
            if (allowed.isNullOrEmpty()) preferences.remove(ALLOWED_PACKAGES) else preferences[ALLOWED_PACKAGES] = allowed
            preferences[SettingsKeys.THEME_MODE.key] = next.themeMode.name
            preferences[SettingsKeys.DYNAMIC_COLOR.key] = next.dynamicColor
            preferences[SettingsKeys.ONBOARDING_DONE.key] = next.onboardingDone
            preferences[SettingsKeys.PARTICLES.key] = next.particles
            if (next.tunnel == null) preferences.remove(SettingsKeys.TUNNEL.key) else preferences[SettingsKeys.TUNNEL.key] = next.tunnel
            preferences[SettingsKeys.TUNNEL_SLOW.key] = next.tunnelSlow
            preferences[SettingsKeys.TUNNEL_BACKDROP.key] = next.tunnelBackdrop.name
            preferences[SettingsKeys.STAR_SYNC.key] = next.starSync
            preferences[SettingsKeys.SONG_INFO.key] = next.songInfo
            preferences[SettingsKeys.SONG_INTRO.key] = next.songIntro.name
        }
    }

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

    fun <T> get(setting: SettingKey<T>): Flow<T> = store.data.map { it[setting.key] ?: setting.resolvedDefault }.distinctUntilChanged()

    suspend fun <T> set(setting: SettingKey<T>, value: T) {
        store.edit { it[setting.key] = value }
    }

    suspend fun <T> reset(setting: SettingKey<T>) {
        store.edit { it.remove(setting.key) }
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

    private companion object {
        val ALLOWED_PACKAGES = stringSetPreferencesKey("allowed_packages")
    }
}
