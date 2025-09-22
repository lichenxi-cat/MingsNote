package com.catli.mingsnote.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.catli.mingsnote.data.model.Note
import com.catli.mingsnote.data.repository.NoteRepository
import com.catli.mingsnote.service.TimeParserService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import javax.inject.Inject

@HiltViewModel
class NoteDetailViewModel @Inject constructor(
    private val noteRepository: NoteRepository,
    private val timeParserService: TimeParserService,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val noteId: Long = savedStateHandle.get<Long>("noteId") ?: -1L

    private val _note = MutableStateFlow<Note?>(null)
    val note: StateFlow<Note?> = _note.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _showReminderDialog = MutableStateFlow(false)
    val showReminderDialog: StateFlow<Boolean> = _showReminderDialog.asStateFlow()

    private val _detectedTimes = MutableStateFlow<List<TimeParserService.ParsedTime>>(emptyList())
    val detectedTimes: StateFlow<List<TimeParserService.ParsedTime>> = _detectedTimes.asStateFlow()

    init {
        if (noteId != -1L) {
            loadNote()
        }
    }

    private fun loadNote() {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                _note.value = noteRepository.getNoteById(noteId)
            } catch (e: Exception) {
                _errorMessage.value = "Failed to load note"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun saveNote(title: String?, content: String) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                // 检测时间引用
                val parsedTimes = timeParserService.parseTimeReferences(content)
                if (parsedTimes.isNotEmpty()) {
                    _detectedTimes.value = parsedTimes
                    _showReminderDialog.value = true
                }

                val reminderTime = parsedTimes.maxByOrNull { it.confidence }?.instant

                val currentNote = _note.value
                if (currentNote != null) {
                    // 更新现有笔记
                    val updatedNote = currentNote.copy(
                        title = title,
                        content = content,
                        updatedAt = Clock.System.now(),
                        hasReminder = reminderTime != null,
                        reminderTime = reminderTime
                    )
                    noteRepository.updateNote(updatedNote)
                    // 立刻同步到界面（用于刷新顶部“最后修改时间”等）
                    _note.value = updatedNote
                } else {
                    // 创建新笔记
                    val newNote = Note(
                        title = title,
                        content = content,
                        hasReminder = reminderTime != null,
                        reminderTime = reminderTime,
                        createdAt = Clock.System.now(),
                        updatedAt = Clock.System.now()
                    )
                    val newId = noteRepository.insertNote(newNote)
                    val createdNote = newNote.copy(id = newId)
                    _note.value = createdNote
                    // 可选：更新路由参数，后续返回或刷新时使用
                    savedStateHandle["noteId"] = newId
                }
            } catch (e: Exception) {
                _errorMessage.value = "Failed to save note"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun deleteNote() {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                _note.value?.let {
                    noteRepository.deleteNote(it)
                }
            } catch (e: Exception) {
                _errorMessage.value = "Failed to delete note"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun dismissReminderDialog() {
        _showReminderDialog.value = false
    }

    fun clearError() {
        _errorMessage.value = null
    }
}