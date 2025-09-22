package com.catli.mingsnote.data.database

import androidx.room.*
import com.catli.mingsnote.data.model.Note
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.Instant

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY createdAt DESC")
    fun getAllNotes(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE id = :noteId")
    suspend fun getNoteById(noteId: Long): Note?

    @Insert
    suspend fun insertNote(note: Note): Long

    @Update
    suspend fun updateNote(note: Note)

    @Delete
    suspend fun deleteNote(note: Note)

    @Query("DELETE FROM notes WHERE id = :noteId")
    suspend fun deleteNoteById(noteId: Long)

    @Query("SELECT * FROM notes WHERE content LIKE '%' || :searchQuery || '%' ORDER BY createdAt DESC")
    fun searchNotes(searchQuery: String): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE hasReminder = 1 AND reminderTime > :currentTime ORDER BY reminderTime ASC")
    fun getUpcomingReminders(currentTime: Instant): Flow<List<Note>>

    @Query("SELECT MAX(sourceTimestamp) FROM notes WHERE source = 'clipboard'")
    suspend fun getLatestClipboardTimestamp(): Instant?
}