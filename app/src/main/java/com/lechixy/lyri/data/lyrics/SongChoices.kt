package com.lechixy.lyri.data.lyrics

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the user set for one song. */
data class SongChoice(
    /** How much later than their own timing the lyrics show; negative for earlier. */
    val offsetMs: Long = 0,
    /** The lyrics picked in place of those found for the song, and their [LyricsCandidate.id]. */
    val lyricsId: Long? = null,
    val lyrics: Lyrics? = null,
)

/** Keeps [SongChoice]s for good, unlike the caches. */
interface SongChoices {
    suspend fun get(key: String): SongChoice
    suspend fun put(key: String, choice: SongChoice)

    /** Emits when a backup brought back choices, so those read before may be others now. */
    val restored: Flow<Unit> get() = emptyFlow()
}

/** The [SongChoice] of the song with this [songChoiceKey], as a backup keeps it. */
@Serializable
data class SavedSong(val key: String, val offsetMs: Long = 0, val lyricsId: Long? = null, val lyrics: Lyrics? = null)

/** The song without its length: players may report that late or a little differently. */
fun songChoiceKey(track: TrackInfo): String = listOf(track.title, track.artist, track.album.orEmpty()).joinToString("|").lowercase()

@Entity(tableName = "song_choice")
data class SongChoiceEntity(@PrimaryKey val key: String, val offsetMs: Long, val lyricsId: Long?, val lyrics: String?)

@Dao
interface SongChoiceDao {
    @Query("SELECT * FROM song_choice WHERE `key` = :key")
    suspend fun get(key: String): SongChoiceEntity?

    @Query("SELECT * FROM song_choice ORDER BY `key`")
    fun all(): Flow<List<SongChoiceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entities: List<SongChoiceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: SongChoiceEntity)

    @Query("DELETE FROM song_choice WHERE `key` = :key")
    suspend fun delete(key: String)
}

class RoomSongChoices(private val dao: SongChoiceDao, private val json: Json) : SongChoices {
    private val restores = MutableSharedFlow<Unit>()
    override val restored: Flow<Unit> = restores

    /** Every choice there is. */
    val all: Flow<List<SavedSong>> = dao.all().map { entities ->
        entities.map { entity -> read(entity).let { SavedSong(entity.key, it.offsetMs, it.lyricsId, it.lyrics) } }
    }

    /** Adds [songs]; they win over what is here. */
    suspend fun restore(songs: List<SavedSong>) {
        if (songs.isEmpty()) return
        dao.put(songs.map { entity(it.key, SongChoice(it.offsetMs, it.lyricsId, it.lyrics)) })
        restores.emit(Unit)
    }

    override suspend fun get(key: String): SongChoice = dao.get(key)?.let(::read) ?: SongChoice()

    private fun entity(key: String, choice: SongChoice) = SongChoiceEntity(key, choice.offsetMs, choice.lyricsId, choice.lyrics?.let { json.encodeToString(it) })

    private fun read(entity: SongChoiceEntity): SongChoice {
        val lyrics = entity.lyrics?.let { runCatching { json.decodeFromString<Lyrics>(it) }.getOrNull() }
        // Lyrics that cannot be read any more leave the song with those found for it.
        return SongChoice(entity.offsetMs, entity.lyricsId.takeIf { lyrics != null }, lyrics)
    }

    override suspend fun put(key: String, choice: SongChoice) =
        if (choice == SongChoice()) dao.delete(key)
        else dao.put(entity(key, choice))
}
