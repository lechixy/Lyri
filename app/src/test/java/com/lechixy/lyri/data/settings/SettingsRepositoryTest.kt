package com.lechixy.lyri.data.settings

import java.time.LocalDate
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** For tests that write more than once, which the file on disk does not always allow on Windows. */
internal class MemoryStore : DataStore<Preferences> {
    override val data = MutableStateFlow(emptyPreferences())
    override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = transform(data.value).also { data.value = it }
}

class SettingsRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private fun TestScope.repository() = SettingsRepository(
        PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "settings.preferences_pb") },
    )

    @Test fun defaultsWhenEmpty() = runTest {
        assertEquals(LyriSettings(), repository().settings.first())
    }

    @Test fun allowedPackagesRoundTrip() = runTest {
        val repo = repository()
        repo.update { it.copy(allowedPackages = setOf("com.spotify.music"), themeMode = ThemeMode.Dark, onboardingDone = true) }
        assertEquals(
            LyriSettings(allowedPackages = setOf("com.spotify.music"), themeMode = ThemeMode.Dark, onboardingDone = true),
            repo.settings.first(),
        )
    }

    @Test fun emptyAllowedSetMeansAll() = runTest {
        val repo = repository()
        // One write per test: a second DataStore write in a row can fail to rename its file on Windows.
        repo.update { it.copy(allowedPackages = emptySet(), onboardingDone = true) }
        assertNull(repo.settings.first().allowedPackages)
    }

    @Test fun amoledThemeRoundTrips() = runTest {
        val repo = repository()
        repo.update { it.copy(themeMode = ThemeMode.Amoled) }
        assertEquals(ThemeMode.Amoled, repo.settings.first().themeMode)
    }

    @Test fun silentPlayersRoundTrip() = runTest {
        val repo = SettingsRepository(MemoryStore())
        repo.update { it.copy(silentPlayers = it.silentPlayers + "com.spotify.music") }
        assertEquals(setOf("com.spotify.music"), repo.settings.first().silentPlayers)
        repo.update { it.copy(silentPlayers = it.silentPlayers - "com.spotify.music") }
        assertEquals(emptySet<String>(), repo.settings.first().silentPlayers)
    }

    @Test fun particlesPersist() = runTest {
        val repo = repository()
        assertEquals(true, repo.settings.first().particles)
        repo.update { it.copy(particles = false) }
        assertEquals(false, repo.settings.first().particles)
    }

    /** Until the user chooses, the tunnel is neither on nor off; a slow device is remembered separately. */
    @Test fun tunnelSettingsRoundTrip() = runTest {
        val repo = repository()
        assertNull(repo.settings.first().tunnel)
        repo.update { it.copy(tunnel = false, tunnelSlow = true, tunnelBackdrop = TunnelBackdrop.Amoled, tunnelWords = TunnelWords.Lines, starSync = false, songInfo = false, songIntro = SongIntro.Card) }
        val saved = repo.settings.first()
        assertEquals(false, saved.tunnel)
        assertEquals(true, saved.tunnelSlow)
        assertEquals(TunnelBackdrop.Amoled, saved.tunnelBackdrop)
        assertEquals(TunnelWords.Lines, saved.tunnelWords)
        assertEquals(false, saved.starSync)
        assertEquals(false, saved.songInfo)
        assertEquals(SongIntro.Card, saved.songIntro)
    }

    @Test fun textSizeRoundTrips() = runTest {
        val repo = repository()
        repo.update { it.copy(textSize = LyricTextSize.ExtraLarge) }
        assertEquals(LyricTextSize.ExtraLarge, repo.settings.first().textSize)
    }

    @Test fun translateRoundTrips() = runTest {
        val repo = repository()
        assertEquals(true, repo.settings.first().romanizedFill)
        repo.update { it.copy(translate = true, romanizedFill = false) }
        assertEquals(true, repo.get(SettingsKeys.TRANSLATE).first())
        assertEquals(true to false, repo.settings.first().run { translate to romanizedFill })
    }

    /** Full screen remembers the song's details on its own. */
    @Test fun coverAndFullScreenRoundTrip() = runTest {
        val repo = repository()
        assertEquals(CoverStyle.Cover, repo.settings.first().coverStyle)
        repo.update { it.copy(coverStyle = CoverStyle.PictureDisc, fullscreenInfo = true, songInfo = false) }
        val saved = repo.settings.first()
        assertEquals(CoverStyle.PictureDisc, saved.coverStyle)
        assertEquals(true to false, saved.fullscreenInfo to saved.songInfo)
        repo.set(SettingsKeys.COVER_STYLE, "Unknown")
        assertEquals(CoverStyle.PictureDisc, repo.settings.first().coverStyle)
    }

    @Test fun songTimesRoundTrip() = runTest {
        val repo = repository()
        assertEquals(false to true, repo.settings.first().run { timeLeft to rollingDigits })
        repo.update { it.copy(timeLeft = true, rollingDigits = false) }
        assertEquals(false to true, repo.get(SettingsKeys.ROLLING_DIGITS).first() to repo.get(SettingsKeys.TIME_LEFT).first())
        assertEquals(true to false, repo.settings.first().run { timeLeft to rollingDigits })
    }

    @Test fun edgeLightRoundTrips() = runTest {
        val repo = repository()
        repo.update { it.copy(edgeLight = EdgeLight.Wave, edgeLightColor = EdgeLightColor.White, edgeLightStrength = 35, edgeLightSize = 80) }
        assertEquals(EdgeLightLook(EdgeLight.Wave, EdgeLightColor.White, 35, 80), repo.settings.first().edgeLightLook)
        assertEquals(EdgeLight.Wave, repo.settings.first().edgeLight)
        assertEquals(EdgeLightColor.White, repo.settings.first().edgeLightColor)
        // A name that is no style is refused.
        repo.set(SettingsKeys.EDGE_LIGHT, "Unknown")
        assertEquals(EdgeLight.Wave, repo.settings.first().edgeLight)
    }

    /** The setting components write single keys; the rest of the app reads them together. */
    @Test fun aSingleSettingShowsInTheWhole() = runTest {
        val repo = repository()
        repo.set(SettingsKeys.THEME_MODE, ThemeMode.Amoled.name)
        assertEquals(ThemeMode.Amoled.name, repo.get(SettingsKeys.THEME_MODE).first())
        assertEquals(LyriSettings(themeMode = ThemeMode.Amoled), repo.settings.first())
    }

    @Test fun theKeysStandForTheSameDefaults() = runTest {
        val repo = repository()
        val defaults = LyriSettings()
        assertEquals(defaults.themeMode.name, repo.get(SettingsKeys.THEME_MODE).first())
        assertEquals(defaults.dynamicColor, repo.get(SettingsKeys.DYNAMIC_COLOR).first())
        assertEquals(defaults.particles, repo.get(SettingsKeys.PARTICLES).first())
        assertEquals(defaults.translate, repo.get(SettingsKeys.TRANSLATE).first())
        assertEquals(defaults.starSync, repo.get(SettingsKeys.STAR_SYNC).first())
        assertEquals(defaults.songIntro.name, repo.get(SettingsKeys.SONG_INTRO).first())
        assertEquals(defaults.textSize.name, repo.get(SettingsKeys.TEXT_SIZE).first())
        assertEquals(defaults.edgeLight.name, repo.get(SettingsKeys.EDGE_LIGHT).first())
        assertEquals(defaults.edgeLightStrength, repo.get(SettingsKeys.EDGE_LIGHT_STRENGTH).first())
        assertEquals(defaults.edgeLightSize, repo.get(SettingsKeys.EDGE_LIGHT_SIZE).first())
        assertEquals(defaults.edgeLightColor.name, repo.get(SettingsKeys.EDGE_LIGHT_COLOR).first())
        assertEquals(defaults.weatherLook.name, repo.get(SettingsKeys.WEATHER_LOOK).first())
        assertEquals(defaults.weatherAmount, repo.get(SettingsKeys.WEATHER_AMOUNT).first())
        assertEquals(defaults.weatherCover, repo.get(SettingsKeys.WEATHER_COVER).first())
        assertEquals(defaults.weatherFrost, repo.get(SettingsKeys.WEATHER_FROST).first())
        assertEquals(defaults.weatherLightning, repo.get(SettingsKeys.WEATHER_LIGHTNING).first())
        assertEquals(defaults.tunnelBackdrop.name, repo.get(SettingsKeys.TUNNEL_BACKDROP).first())
        assertEquals(defaults.tunnelWords.name, repo.get(SettingsKeys.TUNNEL_WORDS).first())
        assertEquals(true, repo.get(SettingsKeys.TUNNEL.copy(defaultValue = true)).first())
    }

    @Test fun theWeatherIsKeptAsItWasChosen() = runTest {
        val repo = repository()
        val chosen = LyriSettings(weatherLook = WeatherLook.Simple, weatherAmount = 150, weatherCover = false, weatherFrost = 80, weatherLightning = false, weatherSlow = true)
        repo.update { chosen }
        assertEquals(chosen, repo.settings.first())
        // That it was slow says something about this device only.
        assertEquals(false, SettingsKeys.WEATHER_SLOW.isExportable)
    }

    /** What nobody chose stays open, so a later version may still decide it. */
    @Test fun anUpdateLeavesTheRestUnset() = runTest {
        val store = MemoryStore()
        SettingsRepository(store).update { it.copy(particles = false) }
        assertEquals(setOf(SettingsKeys.PARTICLES.key), store.data.value.asMap().keys)
    }

    @Test fun settingsThatCannotBeReadCountAsUnset() = runTest {
        val broken = object : DataStore<Preferences> {
            override val data = flow<Preferences> { throw IOException("disk") }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = throw IOException("disk")
        }
        assertEquals(LyriSettings(), SettingsRepository(broken).settings.first())
        assertEquals(70, SettingsRepository(broken).get(SettingsKeys.OVERLAY_OPACITY).first())
    }

    @Test fun nonsenseIsNotStored() = runTest {
        val store = MemoryStore()
        SettingsRepository(store).run {
            set(SettingsKeys.THEME_MODE, "Pink")
            set(SettingsKeys.OVERLAY_OPACITY, 101)
        }
        assertTrue(store.data.value.asMap().isEmpty())
    }

    @Test fun resetGoesBackToTheDefault() = runTest {
        val store = MemoryStore()
        store.edit { it[SettingsKeys.TUNNEL.key] = true }
        val repo = SettingsRepository(store)
        assertEquals(true, repo.settings.first().tunnel)
        repo.reset(SettingsKeys.TUNNEL)
        assertNull(repo.settings.first().tunnel)
    }

    @Test fun theFirstStartAndANewVersionShowWhatsNewOnce() = runTest {
        val repo = SettingsRepository(MemoryStore())
        assertTrue(repo.recordStartupVersion("v1.0.0"))
        assertFalse(repo.recordStartupVersion("V1.0.0"))
        assertTrue(repo.recordStartupVersion("1.1.0"))
    }

    @Test fun aStarIsAskedForOnceAfterThreeDaysOfUse() = runTest {
        val settings = SettingsRepository(MemoryStore())
        val monday = LocalDate.of(2027, 1, 4)
        repeat(3) { assertFalse(settings.recordDayForStar(monday)) }
        // Days in between do not matter, only those with the app open.
        assertFalse(settings.recordDayForStar(monday.plusDays(1)))
        assertTrue(settings.recordDayForStar(monday.plusDays(31)))
        // Still due while something stood in the way that day.
        assertTrue(settings.recordDayForStar(monday.plusDays(31)))
        settings.set(SettingsKeys.STAR_ASKED, true)
        assertFalse(settings.recordDayForStar(monday.plusDays(32)))
    }
}
