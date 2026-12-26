package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val role: String, // "user" or "jarvis"
    val text: String,
    val languageCode: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "voice_notes")
data class VoiceNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val content: String,
    val languageCode: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestamp DESC")
    fun getAllMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE text LIKE '%' || :query || '%' ORDER BY timestamp DESC")
    fun searchMessages(query: String): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("DELETE FROM chat_messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM chat_messages")
    suspend fun deleteAll()
}

@Dao
interface VoiceNoteDao {
    @Query("SELECT * FROM voice_notes ORDER BY timestamp DESC")
    fun getAllNotes(): Flow<List<VoiceNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: VoiceNoteEntity)

    @Query("DELETE FROM voice_notes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM voice_notes")
    suspend fun deleteAll()
}

@Database(
    entities = [ChatMessageEntity::class, VoiceNoteEntity::class],
    version = 1,
    exportSchema = false
)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun voiceNoteDao(): VoiceNoteDao

    companion object {
        @Volatile
        private var instance: JarvisDatabase? = null

        fun getInstance(context: Context): JarvisDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    JarvisDatabase::class.java,
                    "jarvis_local.db"
                ).build().also { instance = it }
            }
        }
    }
}

class JarvisRepository(private val database: JarvisDatabase) {
    val allMessages: Flow<List<ChatMessageEntity>> = database.chatDao().getAllMessages()
    val allNotes: Flow<List<VoiceNoteEntity>> = database.voiceNoteDao().getAllNotes()

    fun searchMessages(query: String): Flow<List<ChatMessageEntity>> {
        return if (query.isBlank()) allMessages else database.chatDao().searchMessages(query.trim())
    }

    suspend fun saveMessage(role: String, text: String, languageCode: String) {
        if (text.isBlank()) return
        database.chatDao().insertMessage(
            ChatMessageEntity(
                role = role,
                text = text.trim(),
                languageCode = languageCode
            )
        )
    }

    suspend fun deleteMessage(id: Long) = database.chatDao().deleteById(id)

    suspend fun deleteAllMessages() = database.chatDao().deleteAll()

    suspend fun saveNote(content: String, languageCode: String, title: String? = null) {
        val clean = content.trim()
        if (clean.isEmpty()) return
        val autoTitle = title?.takeIf { it.isNotBlank() } ?: clean.split(Regex("\\s+")).take(5).joinToString(" ")
        database.voiceNoteDao().insertNote(
            VoiceNoteEntity(
                title = autoTitle,
                content = clean,
                languageCode = languageCode
            )
        )
    }

    suspend fun deleteNote(id: Long) = database.voiceNoteDao().deleteById(id)

    suspend fun deleteAllNotes() = database.voiceNoteDao().deleteAll()
}
