package com.lechixy.lyri.data.favorites

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

/** Words of a song that the user likes, one line or a few, with the album's colours as they were then. */
@Serializable
@Entity(tableName = "favorite_line", primaryKeys = ["title", "artist", "text"])
data class FavoriteLine(
    val title: String,
    val artist: String,
    /** Its lines, one under another. */
    val text: String,
    val savedAt: Long,
    val primary: Int,
    val secondary: Int,
    val tertiary: Int,
) {
    val id: FavoriteId get() = FavoriteId(title, artist, text)
}

/** What makes two favourites the same. */
data class FavoriteId(val title: String, val artist: String, val text: String)

@Dao
interface FavoriteLineDao {
    @Query("SELECT * FROM favorite_line ORDER BY savedAt DESC, text")
    fun all(): Flow<List<FavoriteLine>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(lines: List<FavoriteLine>)

    @Query("DELETE FROM favorite_line WHERE title = :title AND artist = :artist AND text = :text")
    suspend fun delete(title: String, artist: String, text: String)
}

class FavoriteLines(private val dao: FavoriteLineDao) {
    /** The newest first. */
    val all: Flow<List<FavoriteLine>> = dao.all()

    /** Adds [line], or takes it out if it is there. */
    suspend fun toggle(line: FavoriteLine) =
        if (dao.all().first().any { it.id == line.id }) dao.delete(line.title, line.artist, line.text) else dao.put(listOf(line))

    /** Adds [lines] from a backup to those here. */
    suspend fun restore(lines: List<FavoriteLine>) {
        if (lines.isNotEmpty()) dao.put(lines)
    }
}

/** The favourite for a [day], counted from any day: each has its turn, from the oldest on. */
internal fun List<FavoriteLine>.ofDay(day: Long): FavoriteLine? =
    if (isEmpty()) null else sortedWith(compareBy({ it.savedAt }, { it.text }))[Math.floorMod(day, size)]
