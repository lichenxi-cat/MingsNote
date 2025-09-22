package com.catli.mingsnote.data.repository

import com.catli.mingsnote.data.database.NoteDao
import com.catli.mingsnote.data.model.Note
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NoteRepository @Inject constructor(
    private val noteDao: NoteDao
) {
    fun getAllNotes(): Flow<List<Note>> = noteDao.getAllNotes()

    suspend fun getNoteById(noteId: Long): Note? = noteDao.getNoteById(noteId)

    suspend fun insertNote(note: Note): Long = noteDao.insertNote(note)

    suspend fun updateNote(note: Note) = noteDao.updateNote(note)

    suspend fun deleteNote(note: Note) = noteDao.deleteNote(note)

    suspend fun deleteNoteById(noteId: Long) = noteDao.deleteNoteById(noteId)

    fun searchNotes(searchQuery: String): Flow<List<Note>> = noteDao.searchNotes(searchQuery)

    fun getUpcomingReminders(currentTime: Instant): Flow<List<Note>> =
        noteDao.getUpcomingReminders(currentTime)

    suspend fun getLatestClipboardTimestamp(): Instant? = noteDao.getLatestClipboardTimestamp()
}