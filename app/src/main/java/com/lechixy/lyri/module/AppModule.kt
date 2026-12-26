package com.lechixy.lyri.module

import com.lechixy.lyri.data.effects.EffectsUpdater
import com.lechixy.lyri.data.effects.LyricEffects
import com.lechixy.lyri.data.emphasis.DefaultEmphasisSource
import com.lechixy.lyri.data.emphasis.EmphasisSource
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.lechixy.lyri.data.lyrics.CreditsRepository
import com.lechixy.lyri.data.lyrics.CreditsSource
import com.lechixy.lyri.data.lyrics.LrcRedClient
import com.lechixy.lyri.data.lyrics.LrclibClient
import com.lechixy.lyri.data.lyrics.LyricsCache
import com.lechixy.lyri.data.lyrics.UnisonClient
import com.lechixy.lyri.data.romanize.LyricsRomanizer
import com.lechixy.lyri.data.romanize.RomanizationSource
import com.lechixy.lyri.data.timing.LrclibPublisher
import com.lechixy.lyri.data.timing.LyricsPublisher
import com.lechixy.lyri.data.translate.LyricsTranslator
import com.lechixy.lyri.data.translate.MlKitTranslator
import com.lechixy.lyri.data.translate.TranslationSource
import com.lechixy.lyri.data.settings.SettingsRepository
import com.lechixy.lyri.data.lyrics.MusicBrainzClient
import com.lechixy.lyri.data.lyrics.LyricsRepository
import com.lechixy.lyri.data.lyrics.LyricsSearch
import com.lechixy.lyri.data.lyrics.LyricsSource
import com.lechixy.lyri.data.lyrics.SongChoices
import com.lechixy.lyri.data.playback.MediaSessionSource
import com.lechixy.lyri.data.playback.PlaybackSource
import com.lechixy.lyri.screens.nowplaying.NowPlayingSession
import com.lechixy.lyri.util.SystemTimeSource
import com.lechixy.lyri.util.TimeSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {
    @Binds abstract fun timeSource(source: SystemTimeSource): TimeSource
    @Binds abstract fun lyricsSource(repository: LyricsRepository): LyricsSource
    @Binds abstract fun lyricsSearch(repository: LyricsRepository): LyricsSearch
    @Binds abstract fun creditsSource(repository: CreditsRepository): CreditsSource
    @Binds abstract fun playbackSource(source: MediaSessionSource): PlaybackSource
    @Binds abstract fun emphasisSource(source: DefaultEmphasisSource): EmphasisSource

    @Binds abstract fun romanizationSource(source: LyricsRomanizer): RomanizationSource

    companion object {
        @Provides @Singleton fun json(): Json = Json { ignoreUnknownKeys = true }

        @Provides @Singleton
        fun translationSource(settings: SettingsRepository, @ApplicationContext context: Context): TranslationSource =
            LyricsTranslator(settings.translationLanguage, MlKitTranslator(context))

        @Provides @Singleton fun lyricsPublisher(http: OkHttpClient): LyricsPublisher = LrclibPublisher(http)

        @Provides @Singleton
        fun themeCatalog(@ApplicationContext context: Context): ThemeCatalog = LyricEffects.load(context).catalog

        @Provides @Singleton
        fun effectsUpdater(http: OkHttpClient, @ApplicationContext context: Context): EffectsUpdater =
            EffectsUpdater(http, LyricEffects.downloaded(context))

        @Provides @Singleton
        fun nowPlayingSession(
            source: PlaybackSource, lyrics: LyricsSource, time: TimeSource, emphasis: EmphasisSource,
            credits: CreditsSource, choices: SongChoices, finder: LyricsSearch, romanizer: RomanizationSource, translator: TranslationSource,
        ) = NowPlayingSession(source, lyrics, time, emphasis, credits, choices, finder, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), romanizer, translator)

        @Provides @Singleton fun okHttp(): OkHttpClient = OkHttpClient()
        @Provides @Singleton fun lrclib(http: OkHttpClient): LrclibClient = LrclibClient(http)
        @Provides @Singleton
        fun lyricsRepository(lrclib: LrclibClient, http: OkHttpClient, cache: LyricsCache, time: TimeSource, settings: SettingsRepository) =
            LyricsRepository(lrclib, cache, time, listOf(UnisonClient(http, time), LrcRedClient(http, time)), settings.lyricsPreferences)

        @Provides @Singleton fun musicBrainz(http: OkHttpClient): MusicBrainzClient = MusicBrainzClient(http)

        @Provides @Singleton @ApplicationScope
        fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        @Provides @Singleton
        fun preferences(@ApplicationContext context: Context): DataStore<Preferences> =
            PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("lyri_settings") }
    }
}
