package com.lechixy.lyri.data.lyrics

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.lechixy.lyri.data.favorites.FavoriteLine
import com.lechixy.lyri.data.favorites.FavoriteLineDao
import com.lechixy.lyri.data.library.LibraryDao
import com.lechixy.lyri.data.library.LibraryEntry
import kotlinx.serialization.json.Json

data class CachedLyrics(val lyrics: Lyrics, val expiresAt: Long)

interface LyricsCache {
    suspend fun get(key: String): CachedLyrics?
    suspend fun put(key: String, entry: CachedLyrics)
}

@Entity(tableName = "lyrics_cache")
data class LyricsCacheEntity(@PrimaryKey val key: String, val json: String, val expiresAt: Long)

@Dao
interface LyricsDao {
    @Query("SELECT * FROM lyrics_cache WHERE `key` = :key")
    suspend fun get(key: String): LyricsCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: LyricsCacheEntity)
}

@Database(
    entities = [LyricsCacheEntity::class, SongChoiceEntity::class, LibraryEntry::class, FavoriteLine::class], version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class LyriDatabase : RoomDatabase() {
    abstract fun lyricsDao(): LyricsDao
    abstract fun songChoiceDao(): SongChoiceDao
    abstract fun libraryDao(): LibraryDao
    abstract fun favoriteLineDao(): FavoriteLineDao
}

class RoomLyricsCache(private val dao: LyricsDao, private val json: Json) : LyricsCache {
    override suspend fun get(key: String): CachedLyrics? = dao.get(key)?.let { entity ->
        // A row written by an older format is treated as a miss and replaced on the next fetch.
        runCatching { CachedLyrics(json.decodeFromString<Lyrics>(entity.json), entity.expiresAt) }.getOrNull()
    }

    override suspend fun put(key: String, entry: CachedLyrics) =
        dao.put(LyricsCacheEntity(key, json.encodeToString(entry.lyrics), entry.expiresAt))
}
