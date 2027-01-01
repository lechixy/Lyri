package com.lechixy.lyri.screens.settings

import androidx.compose.runtime.rememberCoroutineScope
import com.lechixy.lyri.data.settings.LocalSettingsRepository
import com.lechixy.lyri.screens.nowplaying.LanguageDownloadLine
import kotlinx.coroutines.launch
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lechixy.lyri.R
import com.lechixy.lyri.components.settings.SettingAction
import com.lechixy.lyri.components.settings.SettingDropdown
import com.lechixy.lyri.components.settings.SettingSlider
import com.lechixy.lyri.components.settings.SettingSwitch
import com.lechixy.lyri.components.settings.SettingsContentWidth
import com.lechixy.lyri.components.settings.SettingsExpander
import com.lechixy.lyri.components.settings.SettingsTopBar
import com.lechixy.lyri.data.lyrics.LyricsProviderId
import com.lechixy.lyri.data.reminder.ReminderMode
import com.lechixy.lyri.data.romanize.WritingSystem
import com.lechixy.lyri.data.settings.EDGE_LIGHT_RANGE
import com.lechixy.lyri.data.settings.CoverStyle
import com.lechixy.lyri.data.settings.EdgeLight
import com.lechixy.lyri.data.settings.EdgeLightColor
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.LyricTextSize
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.data.settings.SongIntro
import com.lechixy.lyri.data.settings.ThemeMode
import com.lechixy.lyri.data.settings.TunnelBackdrop
import com.lechixy.lyri.data.settings.TunnelWords
import com.lechixy.lyri.data.settings.FROST_RANGE
import com.lechixy.lyri.data.settings.WEATHER_RANGE
import com.lechixy.lyri.data.settings.WeatherLook
import com.lechixy.lyri.screens.nowplaying.label
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed
import com.lechixy.lyri.screens.nowplaying.motion.wordVibrator
import com.lechixy.lyri.screens.nowplaying.rememberTunnel
import com.lechixy.lyri.screens.nowplaying.weather.realWeatherSupported
import com.lechixy.lyri.screens.nowplaying.weather.rememberRealWeather
import com.lechixy.lyri.util.LanguageUtils
import com.lechixy.lyri.util.openNotificationAccess
import com.lechixy.lyri.util.openScreenSaver
import java.text.Normalizer
import java.util.Locale

internal const val LRCLIB_URL = "https://lrclib.net"
private const val KUROMOJI_URL = "https://github.com/atilika/kuromoji"
internal const val MUSICBRAINZ_URL = "https://musicbrainz.org"

/** One setting, or one group of them that opens: where it stands, what finds it in the search, and how it looks. */
internal data class SettingsEntry(
    val id: String,
    val title: Int,
    val description: Int?,
    val destination: SettingsDestinations,
    val group: Int,
    val searchTerms: List<Int> = emptyList(),
    val content: @Composable () -> Unit,
)

/** Whether every word of [query] is in the texts; case, accents and the Turkish dotless i make no difference. */
internal fun matchesSettingsQuery(query: String, title: String, description: String, category: String, locale: Locale): Boolean {
    fun normalize(text: String) = Normalizer.normalize(text.lowercase(locale), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace('ı', 'i')
    val haystack = normalize("$title $description $category")
    return normalize(query).split(Regex("\\s+")).all { it in haystack }
}

@Composable
internal fun settingsCatalog(viewModel: SettingsViewModel): List<SettingsEntry> {
    val general = SettingsDestinations.GENERAL
    val source = SettingsDestinations.SOURCE
    val appearance = SettingsDestinations.APPEARANCE
    val backup = LocalSettingsBackupActions.current
    val device = LocalContext.current
    val vibrates = remember(device) { device.wordVibrator() != null }
    return listOfNotNull(
        SettingsEntry("language", R.string.settings_app_language, null, general, R.string.settings_group_language) { LanguageSetting() },
        SettingsEntry("access", R.string.settings_access, R.string.permission_body, general, R.string.settings_access) { AccessSetting(viewModel) },
        SettingsEntry("song-reminder", R.string.settings_reminder, R.string.settings_reminder_summary, general, R.string.settings_group_notifications,
            searchTerms = ReminderMode.entries.map { it.label } + R.string.settings_notifications_allow) { ReminderSetting() },
        SettingsEntry("backup-location", R.string.settings_backup_location, null, general, R.string.settings_group_backup) {
            SettingAction(
                stringResource(R.string.settings_backup_location), { backup?.chooseAutomaticLocation?.invoke() },
                description = if (backup?.customLocationSelected == true) stringResource(R.string.settings_backup_location_custom_summary) else backup?.defaultPath,
                icon = R.drawable.ic_folder, enabled = backup?.enabled == true,
            )
        },
        SettingsEntry("import-settings", R.string.settings_backup_import, R.string.settings_backup_import_description, general, R.string.settings_group_backup) {
            SettingAction(
                stringResource(R.string.settings_backup_import), { backup?.importSettings?.invoke() },
                description = stringResource(R.string.settings_backup_import_description), icon = R.drawable.ic_download, enabled = backup?.enabled == true,
            )
        },
        SettingsEntry("export-settings", R.string.settings_backup_export, R.string.settings_backup_export_description, general, R.string.settings_group_backup) {
            SettingAction(
                stringResource(R.string.settings_backup_export), { backup?.exportSettings?.invoke() },
                description = stringResource(R.string.settings_backup_export_description), icon = R.drawable.ic_upload, enabled = backup?.enabled == true,
            )
        },
        SettingsEntry("crash-reports", R.string.settings_crash_reports, R.string.settings_crash_reports_description, general, R.string.settings_group_privacy) {
            SettingSwitch(
                SettingsKeys.CRASH_REPORTS, stringResource(R.string.settings_crash_reports),
                description = stringResource(R.string.settings_crash_reports_description), icon = R.drawable.ic_lock,
            )
        },
        SettingsEntry("tour", R.string.settings_tour, R.string.settings_tour_summary, general, R.string.settings_group_help) {
            SettingAction(
                stringResource(R.string.settings_tour), viewModel::restartOnboarding,
                description = stringResource(R.string.settings_tour_summary), icon = R.drawable.ic_wand_stars,
            )
        },
        SettingsEntry("music-apps", R.string.settings_music_apps, R.string.settings_music_apps_hint, source, R.string.settings_music_apps) {
            MusicAppsSetting(viewModel)
        },
        SettingsEntry("lyrics-providers", R.string.settings_lyrics_providers, R.string.settings_lyrics_providers_summary, source, R.string.settings_lyrics_section,
            searchTerms = listOf(R.string.settings_words_first, R.string.credit_unison, R.string.credit_lrcred, R.string.credit_lrclib)) { LyricsProvidersSetting(viewModel) },
        SettingsEntry("unison", R.string.credit_unison, R.string.credit_unison_summary, source, R.string.settings_group_credits) {
            CreditSetting(R.string.credit_unison, R.string.credit_unison_summary, LyricsProviderId.Unison.url)
        },
        SettingsEntry("lrcred", R.string.credit_lrcred, R.string.credit_lrcred_summary, source, R.string.settings_group_credits) {
            CreditSetting(R.string.credit_lrcred, R.string.credit_lrcred_summary, LyricsProviderId.LrcRed.url)
        },
        SettingsEntry("lrclib", R.string.credit_lrclib, R.string.credit_lrclib_summary, source, R.string.settings_group_credits) {
            CreditSetting(R.string.credit_lrclib, R.string.credit_lrclib_summary, LRCLIB_URL)
        },
        SettingsEntry("musicbrainz", R.string.credit_musicbrainz, R.string.credit_musicbrainz_summary, source, R.string.settings_group_credits) {
            CreditSetting(R.string.credit_musicbrainz, R.string.credit_musicbrainz_summary, MUSICBRAINZ_URL)
        },
        SettingsEntry("kuromoji", R.string.credit_kuromoji, R.string.credit_kuromoji_summary, source, R.string.settings_group_credits) {
            CreditSetting(R.string.credit_kuromoji, R.string.credit_kuromoji_summary, KUROMOJI_URL)
        },
        SettingsEntry("theme", R.string.settings_theme, null, appearance, R.string.settings_colour,
            searchTerms = listOf(R.string.settings_theme_light, R.string.settings_theme_dark, R.string.settings_theme_amoled)) {
            SettingDropdown(
                SettingsKeys.THEME_MODE, stringResource(R.string.settings_theme),
                options = ThemeMode.entries.map { it.name to stringResource(it.label) },
                icon = R.drawable.ic_dark_mode,
            )
        },
        SettingsEntry("dynamic-color", R.string.settings_dynamic_color, R.string.settings_dynamic_color_summary, appearance, R.string.settings_colour) {
            SettingSwitch(
                SettingsKeys.DYNAMIC_COLOR, stringResource(R.string.settings_dynamic_color),
                description = stringResource(R.string.settings_dynamic_color_summary), icon = R.drawable.ic_palette,
            )
        }.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
        SettingsEntry("text-size", R.string.settings_text_size, R.string.settings_text_size_summary, appearance, R.string.settings_lyrics_section,
            searchTerms = LyricTextSize.entries.map { it.label }) {
            SettingDropdown(
                SettingsKeys.TEXT_SIZE, stringResource(R.string.settings_text_size), description = stringResource(R.string.settings_text_size_summary),
                options = LyricTextSize.entries.map { it.name to stringResource(it.label) }, icon = R.drawable.ic_text_size,
            )
        },
        SettingsEntry("particles", R.string.settings_particles, R.string.settings_particles_summary, appearance, R.string.settings_lyrics_section) {
            SettingSwitch(
                SettingsKeys.PARTICLES, stringResource(R.string.settings_particles),
                description = stringResource(R.string.settings_particles_summary), icon = R.drawable.ic_wand_stars,
            )
        },
        SettingsEntry("star-sync", R.string.star_sync, R.string.settings_star_sync_summary, appearance, R.string.settings_lyrics_section) {
            SettingSwitch(
                SettingsKeys.STAR_SYNC, stringResource(R.string.star_sync),
                description = stringResource(R.string.settings_star_sync_summary), icon = R.drawable.ic_star_sync,
            )
        },
        SettingsEntry("song-mood", R.string.settings_song_mood, R.string.settings_song_mood_summary, appearance, R.string.settings_lyrics_section) {
            SettingSwitch(
                SettingsKeys.SONG_MOOD, stringResource(R.string.settings_song_mood),
                description = stringResource(R.string.settings_song_mood_summary), icon = R.drawable.ic_mood,
            )
        },
        SettingsEntry("weather-look", R.string.settings_weather, R.string.settings_weather_summary, appearance, R.string.settings_lyrics_section,
            searchTerms = listOf(R.string.settings_weather_look, R.string.settings_weather_amount, R.string.settings_weather_cover, R.string.settings_weather_frost, R.string.settings_weather_lightning) + WeatherLook.entries.map { it.label }) {
            WeatherSetting(viewModel)
        }.takeIf { realWeatherSupported },
        SettingsEntry("word-haptics", R.string.settings_word_haptics, R.string.settings_word_haptics_summary, appearance, R.string.settings_lyrics_section) {
            SettingSwitch(
                SettingsKeys.WORD_HAPTICS, stringResource(R.string.settings_word_haptics),
                description = stringResource(R.string.settings_word_haptics_summary), icon = R.drawable.ic_vibration,
            )
        }.takeIf { vibrates },
        SettingsEntry("edge-light", R.string.settings_edge_light, R.string.settings_edge_light_summary, appearance, R.string.settings_lyrics_section,
            searchTerms = listOf(R.string.settings_edge_light_color, R.string.settings_edge_light_strength, R.string.settings_edge_light_size) + EdgeLight.entries.map { it.label }) { EdgeLightSetting(viewModel) },
        SettingsEntry("romanized", R.string.settings_romanized, R.string.settings_romanized_summary, appearance, R.string.settings_lyrics_section,
            searchTerms = WritingSystem.entries.map { it.label } + R.string.settings_romanized_fill) { RomanizedSetting() },
        SettingsEntry("translate", R.string.settings_translate, R.string.settings_translate_summary, appearance, R.string.settings_lyrics_section,
            searchTerms = listOf(R.string.settings_translate_to, R.string.settings_languages)) { TranslationSettings() },
        SettingsEntry("song-intro", R.string.settings_song_intro, R.string.settings_song_intro_summary, appearance, R.string.settings_lyrics_section,
            searchTerms = SongIntro.entries.map { it.label }) {
            SettingDropdown(
                SettingsKeys.SONG_INTRO, stringResource(R.string.settings_song_intro), description = stringResource(R.string.settings_song_intro_summary),
                options = SongIntro.entries.map { it.name to stringResource(it.label) }, icon = R.drawable.ic_song_info,
            )
        },
        SettingsEntry("cover-style", R.string.settings_cover_style, R.string.settings_cover_style_summary, appearance, R.string.settings_lyrics_section,
            searchTerms = CoverStyle.entries.map { it.label }) {
            SettingDropdown(
                SettingsKeys.COVER_STYLE, stringResource(R.string.settings_cover_style), description = stringResource(R.string.settings_cover_style_summary),
                options = CoverStyle.entries.map { it.name to stringResource(it.label) }, icon = R.drawable.ic_record,
            )
        },
        SettingsEntry("fullscreen-info", R.string.settings_fullscreen_info, R.string.settings_fullscreen_info_summary, appearance, R.string.settings_lyrics_section) {
            SettingSwitch(
                SettingsKeys.FULLSCREEN_INFO, stringResource(R.string.settings_fullscreen_info),
                description = stringResource(R.string.settings_fullscreen_info_summary), icon = R.drawable.ic_fullscreen,
            )
        },
        SettingsEntry("time-left", R.string.settings_time_left, R.string.settings_time_left_summary, appearance, R.string.settings_lyrics_section) {
            SettingSwitch(
                SettingsKeys.TIME_LEFT, stringResource(R.string.settings_time_left),
                description = stringResource(R.string.settings_time_left_summary), icon = R.drawable.ic_lyrics_timing,
            )
        },
        SettingsEntry("rolling-digits", R.string.settings_rolling_digits, R.string.settings_rolling_digits_summary, appearance, R.string.settings_lyrics_section) {
            SettingSwitch(
                SettingsKeys.ROLLING_DIGITS, stringResource(R.string.settings_rolling_digits),
                description = stringResource(R.string.settings_rolling_digits_summary), icon = R.drawable.ic_numbers,
            )
        },
        SettingsEntry("tunnel", R.string.tunnel_view, R.string.settings_tunnel_summary, appearance, R.string.settings_lyrics_section,
            searchTerms = listOf(R.string.settings_tunnel_words, R.string.settings_tunnel_backdrop) + TunnelWords.entries.map { it.label } + TunnelBackdrop.entries.map { it.label }) { TunnelSetting(viewModel) },
        SettingsEntry("stage", R.string.stage, R.string.settings_stage_summary, SettingsDestinations.FLOATING, R.string.settings_stage_section) {
            val context = LocalContext.current
            SettingAction(stringResource(R.string.stage), context::openScreenSaver, description = stringResource(R.string.settings_stage_summary), icon = R.drawable.ic_stage)
        },
        SettingsEntry("passenger", R.string.passenger, R.string.settings_passenger_summary, SettingsDestinations.FLOATING, R.string.settings_passenger_section,
            searchTerms = listOf(R.string.settings_passenger_open)) { PassengerSetting() },
        SettingsEntry("pip", R.string.settings_pip, R.string.settings_pip_summary, SettingsDestinations.FLOATING, R.string.settings_pip_section) {
            SettingSwitch(
                SettingsKeys.PIP, stringResource(R.string.settings_pip),
                description = stringResource(R.string.settings_pip_summary), icon = R.drawable.ic_fullscreen_exit,
            )
        },
        SettingsEntry("overlay", R.string.settings_overlay, R.string.settings_overlay_summary, SettingsDestinations.FLOATING, R.string.settings_overlay_section,
            searchTerms = listOf(R.string.settings_overlay_size, R.string.settings_overlay_opacity, R.string.settings_overlay_next_line, R.string.settings_overlay_locked)) {
            OverlaySettings()
        },
        SettingsEntry("library-backup", R.string.library_export, R.string.library_export_summary, SettingsDestinations.LIBRARY, R.string.library_backup,
            searchTerms = listOf(R.string.library_import, R.string.library_reset_all)) { LibraryBackupSettings() },
    )
}

private val WeatherLook.label: Int get() = when (this) {
    WeatherLook.Automatic -> R.string.song_intro_automatic
    WeatherLook.Realistic -> R.string.weather_realistic
    WeatherLook.Simple -> R.string.weather_simple
}

private val SongIntro.label: Int get() = when (this) {
    SongIntro.Automatic -> R.string.song_intro_automatic
    SongIntro.Details -> R.string.song_intro_details
    SongIntro.Card -> R.string.song_intro_card
    SongIntro.Off -> R.string.option_off
}

private val LyricTextSize.label: Int get() = when (this) {
    LyricTextSize.Small -> R.string.text_size_small
    LyricTextSize.Normal -> R.string.text_size_normal
    LyricTextSize.Large -> R.string.text_size_large
    LyricTextSize.ExtraLarge -> R.string.text_size_extra_large
}

private val ThemeMode.label: Int get() = when (this) {
    ThemeMode.System -> R.string.settings_theme_system
    ThemeMode.Light -> R.string.settings_theme_light
    ThemeMode.Dark -> R.string.settings_theme_dark
    ThemeMode.Amoled -> R.string.settings_theme_amoled
}

/** Shows and changes the language that the system keeps for the app. */
@Composable
private fun LanguageSetting() {
    val context = LocalContext.current
    var language by remember { mutableStateOf(LanguageUtils.getCurrentAppLanguage(context)) }
    // The user may have changed it in the system's settings meanwhile.
    LifecycleResumeEffect(context) {
        language = LanguageUtils.getCurrentAppLanguage(context)
        onPauseOrDispose { }
    }
    val repository = LocalSettingsRepository.current
    val scope = rememberCoroutineScope()
    val change: (String) -> Unit = { tag ->
        language = tag
        scope.launch {
            repository.set(SettingsKeys.APP_LANGUAGE, tag)
            LanguageUtils.updateAppLocale(context, tag)
        }
    }
    SettingDropdown(
        title = stringResource(R.string.settings_app_language),
        value = language,
        options = listOf(LanguageUtils.SYSTEM to stringResource(R.string.settings_theme_system), "en" to "English", "tr" to "Türkçe"),
        onValueChanged = change,
        icon = R.drawable.ic_language,
        onReset = if (language != LanguageUtils.SYSTEM) ({ change(LanguageUtils.SYSTEM) }) else null,
    )
}

@Composable
private fun AccessSetting(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val granted by viewModel.hasPermission.collectAsStateWithLifecycle()
    SettingAction(
        title = stringResource(if (granted) R.string.settings_permission_granted else R.string.settings_permission_missing),
        description = stringResource(R.string.permission_body),
        icon = R.drawable.ic_notifications,
        onClick = { context.openNotificationAccess() },
    )
}

@Composable
private fun MusicAppsSetting(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val apps by viewModel.musicApps.collectAsStateWithLifecycle()
    val allowed = settings?.allowedPackages
    SettingsExpander(
        title = stringResource(R.string.settings_music_apps),
        description = stringResource(R.string.settings_music_apps_hint),
        icon = R.drawable.ic_apps,
        initiallyExpanded = true,
        onReset = if (allowed != null) viewModel::allowEveryApp else null,
    ) {
        if (apps?.isEmpty() == true) Text(stringResource(R.string.settings_music_apps_empty), Modifier.padding(8.dp))
        apps?.forEach { app ->
            SettingSwitch(
                title = app.label,
                checked = allowed?.contains(app.packageName) ?: true,
                onCheckedChange = { viewModel.setAllowed(app.packageName, it) },
                leading = app.icon?.let { icon -> { Image(icon, null, Modifier.padding(end = 16.dp).size(32.dp)) } },
            )
        }
    }
}

@Composable
private fun CreditSetting(title: Int, description: Int, url: String) {
    val uriHandler = LocalUriHandler.current
    SettingAction(
        title = stringResource(title), description = stringResource(description), icon = R.drawable.ic_music_note,
        onClick = { runCatching { uriHandler.openUri(url) } },
    )
}

@Composable
private fun EdgeLightSetting(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    SettingsExpander(
        title = stringResource(R.string.settings_edge_light),
        description = stringResource(R.string.settings_edge_light_summary),
        icon = R.drawable.ic_edge_light,
        initiallyExpanded = true,
    ) {
        SettingDropdown(
            SettingsKeys.EDGE_LIGHT, stringResource(R.string.settings_edge_light_style),
            options = EdgeLight.entries.map { it.name to stringResource(it.label) },
            icon = R.drawable.ic_wand_stars,
        )
        SettingDropdown(
            SettingsKeys.EDGE_LIGHT_COLOR, stringResource(R.string.settings_edge_light_color),
            options = EdgeLightColor.entries.map { it.name to stringResource(it.label) },
            icon = R.drawable.ic_palette,
            enabled = settings?.edgeLight != EdgeLight.Off,
        )
        for ((key, title) in listOf(SettingsKeys.EDGE_LIGHT_STRENGTH to R.string.settings_edge_light_strength, SettingsKeys.EDGE_LIGHT_SIZE to R.string.settings_edge_light_size)) {
            SettingSlider(key, stringResource(title), EDGE_LIGHT_RANGE, settings?.edgeLight != EdgeLight.Off)
        }
    }
}

@Composable
private fun WeatherSetting(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val shows = settings?.songMood != false
    // The rest is only about the realistic ones.
    val realistic = shows && rememberRealWeather(settings ?: LyriSettings())
    SettingsExpander(
        title = stringResource(R.string.settings_weather),
        description = stringResource(R.string.settings_weather_summary),
        icon = R.drawable.ic_weather,
        initiallyExpanded = true,
    ) {
        SettingDropdown(
            SettingsKeys.WEATHER_LOOK, stringResource(R.string.settings_weather_look), description = stringResource(R.string.settings_weather_look_summary),
            options = WeatherLook.entries.map { it.name to stringResource(it.label) }, icon = R.drawable.ic_wand_stars, enabled = shows,
        )
        SettingSlider(SettingsKeys.WEATHER_AMOUNT, stringResource(R.string.settings_weather_amount), WEATHER_RANGE, realistic)
        SettingSwitch(
            SettingsKeys.WEATHER_COVER, stringResource(R.string.settings_weather_cover),
            description = stringResource(R.string.settings_weather_cover_summary), icon = R.drawable.ic_cover, enabled = realistic,
        )
        SettingSlider(SettingsKeys.WEATHER_FROST, stringResource(R.string.settings_weather_frost), FROST_RANGE, realistic)
        SettingSwitch(
            SettingsKeys.WEATHER_LIGHTNING, stringResource(R.string.settings_weather_lightning),
            description = stringResource(R.string.settings_weather_lightning_summary), icon = R.drawable.ic_wand_stars, enabled = realistic,
        )
    }
}

@Composable
private fun TunnelSetting(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val automatic = rememberTunnel((settings ?: LyriSettings()).copy(tunnel = null), rememberMotionAllowed(particles = true))
    val key = remember(automatic) { SettingsKeys.TUNNEL.copy(defaultValue = automatic) }
    SettingsExpander(
        title = stringResource(R.string.tunnel_view),
        description = stringResource(R.string.settings_tunnel_summary),
        icon = R.drawable.ic_tunnel,
        toggleKey = key,
        initiallyExpanded = true,
    ) { enabled ->
        SettingDropdown(
            SettingsKeys.TUNNEL_WORDS, stringResource(R.string.settings_tunnel_words),
            options = TunnelWords.entries.map { it.name to stringResource(it.label) },
            icon = R.drawable.ic_nav_lyrics,
            enabled = enabled,
        )
        SettingDropdown(
            SettingsKeys.TUNNEL_BACKDROP, stringResource(R.string.settings_tunnel_backdrop),
            options = TunnelBackdrop.entries.map { it.name to stringResource(it.label) },
            icon = R.drawable.ic_backdrop_album,
            enabled = enabled,
        )
    }
}

internal fun LazyListScope.groupedSettings(entries: List<SettingsEntry>, includeCategory: Boolean = false) {
    entries.groupBy { it.destination to it.group }.forEach { (section, groupEntries) ->
        val (category, group) = section
        item("heading:${category.name}:$group") {
            val groupName = stringResource(group)
            SettingsGroupTitle(if (includeCategory) "${stringResource(category.titleRes)} · $groupName" else groupName)
        }
        items(groupEntries, key = { it.id }) { it.content() }
    }
}

@Composable
internal fun SettingsGroupTitle(title: String) {
    Text(
        title, Modifier.padding(start = 8.dp, top = 10.dp, bottom = 2.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
internal fun SettingsPage(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    Scaffold(modifier = modifier, topBar = { SettingsTopBar(title, onBack) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = SettingsContentWidth).fillMaxSize(),
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun SettingsCategoryScreen(destination: SettingsDestinations, viewModel: SettingsViewModel, onBackClick: () -> Unit, modifier: Modifier = Modifier) {
    val entries = settingsCatalog(viewModel).filter { it.destination == destination }
    SettingsPage(stringResource(destination.titleRes), onBackClick, modifier) { groupedSettings(entries) }
}
