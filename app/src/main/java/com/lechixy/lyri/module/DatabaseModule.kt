package com.lechixy.lyri.module

import android.content.Context
import androidx.room.Room
import com.lechixy.lyri.data.favorites.FavoriteLines
import com.lechixy.lyri.data.library.LibraryRepository
import com.lechixy.lyri.data.lyrics.CreditsCache
import com.lechixy.lyri.data.lyrics.LyriDatabase
import com.lechixy.lyri.data.lyrics.LyricsCache
import com.lechixy.lyri.data.lyrics.RoomCreditsCache
import com.lechixy.lyri.data.lyrics.RoomLyricsCache
import com.lechixy.lyri.data.lyrics.RoomSongChoices
import com.lechixy.lyri.data.lyrics.SongChoices
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.serialization.json.Json

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): LyriDatabase =
        Room.databaseBuilder(context, LyriDatabase::class.java, "lyri.db").build()

    @Provides @Singleton
    fun lyricsCache(database: LyriDatabase, json: Json): LyricsCache = RoomLyricsCache(database.lyricsDao(), json)

    @Provides @Singleton
    fun creditsCache(database: LyriDatabase, json: Json): CreditsCache = RoomCreditsCache(database.lyricsDao(), json)

    @Provides @Singleton
    fun roomSongChoices(database: LyriDatabase, json: Json): RoomSongChoices = RoomSongChoices(database.songChoiceDao(), json)

    @Provides
    fun songChoices(choices: RoomSongChoices): SongChoices = choices

    @Provides @Singleton
    fun favoriteLines(database: LyriDatabase): FavoriteLines = FavoriteLines(database.favoriteLineDao())

    @Provides @Singleton
    fun library(database: LyriDatabase, json: Json): LibraryRepository = LibraryRepository(database.libraryDao(), json)
}
