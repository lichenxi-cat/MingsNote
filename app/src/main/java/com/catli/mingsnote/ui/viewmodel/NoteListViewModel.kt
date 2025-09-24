package com.catli.mingsnote.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.catli.mingsnote.data.model.Note
import com.catli.mingsnote.data.repository.NoteRepository
import com.catli.mingsnote.service.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NoteListViewModel @Inject constructor(
    private val noteRepository: NoteRepository,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val notes: StateFlow<List<Note>> = searchQuery
        .flatMapLatest { query ->
            if (query.isEmpty()) {
                noteRepository.getAllNotes()
            } else {
                noteRepository.searchNotes(query)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun deleteNote(note: Note) {
        viewModelScope.launch {
            // 先取消未触发的提醒
            if (note.hasReminder && note.reminderTime != null) {
                ReminderScheduler.cancel(appContext, note.id, note.reminderTime)
            }
            noteRepository.deleteNote(note)
        }
    }

    fun deleteNoteById(noteId: Long) {
        viewModelScope.launch {
            // 尝试读取以取消提醒
            val existing = noteRepository.getNoteById(noteId)
            if (existing != null && existing.hasReminder && existing.reminderTime != null) {
                ReminderScheduler.cancel(appContext, existing.id, existing.reminderTime)
            }
            noteRepository.deleteNoteById(noteId)
        }
    }
}