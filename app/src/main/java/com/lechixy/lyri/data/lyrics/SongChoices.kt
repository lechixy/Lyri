package com.lechixy.lyri.data.lyrics

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.serialization.json.Json

/** What the user set for one song. */
data class SongChoice(
    /** How much later than their own timing the lyrics show; negative for earlier. */
    val offsetMs: Long = 0,
    /** The lyrics picked in place of those found for the song, and their id at lrclib. */
    val lyricsId: Long? = null,
    val lyrics: Lyrics? = null,
)

/** Keeps [SongChoice]s for good, unlike the caches. */
interface SongChoices {
    suspend fun get(key: String): SongChoice
    suspend fun put(key: String, choice: SongChoice)
}

/** The song without its length: players may report that late or a little differently. */
fun songChoiceKey(track: TrackInfo): String = listOf(track.title, track.artist, track.album.orEmpty()).joinToString("|").lowercase()

@Entity(tableName = "song_choice")
data class SongChoiceEntity(@PrimaryKey val key: String, val offsetMs: Long, val lyricsId: Long?, val lyrics: String?)

@Dao
interface SongChoiceDao {
    @Query("SELECT * FROM song_choice WHERE `key` = :key")
    suspend fun get(key: String): SongChoiceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: SongChoiceEntity)

    @Query("DELETE FROM song_choice WHERE `key` = :key")
    suspend fun delete(key: String)
}

class RoomSongChoices(private val dao: SongChoiceDao, private val json: Json) : SongChoices {
    override suspend fun get(key: String): SongChoice {
        val entity = dao.get(key) ?: return SongChoice()
        val lyrics = entity.lyrics?.let { runCatching { json.decodeFromString<Lyrics>(it) }.getOrNull() }
        // Lyrics that cannot be read any more leave the song with those found for it.
        return SongChoice(entity.offsetMs, entity.lyricsId.takeIf { lyrics != null }, lyrics)
    }

    override suspend fun put(key: String, choice: SongChoice) =
        if (choice == SongChoice()) dao.delete(key)
        else dao.put(SongChoiceEntity(key, choice.offsetMs, choice.lyricsId, choice.lyrics?.let { json.encodeToString(it) }))
}
