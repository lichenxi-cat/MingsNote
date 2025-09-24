package com.catli.mingsnote.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.catli.mingsnote.data.model.Note
import com.catli.mingsnote.data.repository.NoteRepository
import com.catli.mingsnote.data.repository.SettingsRepository
import com.catli.mingsnote.service.TimeParserService
import com.catli.mingsnote.service.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import javax.inject.Inject
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext

@HiltViewModel
class NoteDetailViewModel @Inject constructor(
    private val noteRepository: NoteRepository,
    private val settingsRepository: SettingsRepository,
    private val timeParserService: TimeParserService,
    private val savedStateHandle: SavedStateHandle,
    @ApplicationContext private val appContext: Context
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
        android.util.Log.d("NoteDetailViewModel", "=== LOAD NOTE DEBUG ====")
        android.util.Log.d("NoteDetailViewModel", "Loading note with ID: $noteId")
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val loadedNote = noteRepository.getNoteById(noteId)
                android.util.Log.d("NoteDetailViewModel", "Note loaded from database:")
                android.util.Log.d("NoteDetailViewModel", "  - ID: ${loadedNote?.id}")
                android.util.Log.d("NoteDetailViewModel", "  - Title: '${loadedNote?.title}'")
                android.util.Log.d("NoteDetailViewModel", "  - Content length: ${loadedNote?.content?.length ?: 0}")
                android.util.Log.d("NoteDetailViewModel", "  - Has image markers: ${loadedNote?.content?.contains("[[IMAGE:") == true}")
                android.util.Log.d("NoteDetailViewModel", "  - Content preview: '${loadedNote?.content?.take(200)}...'")
                _note.value = loadedNote
                android.util.Log.d("NoteDetailViewModel", "Note set to LiveData")
            } catch (e: Exception) {
                android.util.Log.e("NoteDetailViewModel", "Error loading note", e)
                _errorMessage.value = "Failed to load note"
            } finally {
                _isLoading.value = false
                android.util.Log.d("NoteDetailViewModel", "=== LOAD NOTE DEBUG END ====")
            }
        }
    }

    fun saveNote(title: String?, content: String) {
        android.util.Log.d("NoteDetailViewModel", "=== ViewModel SAVE DEBUG ===")
        android.util.Log.d("NoteDetailViewModel", "saveNote called with title='$title', content length=${content.length}")
        android.util.Log.d("NoteDetailViewModel", "Content preview: '${content.take(200)}...'")
        android.util.Log.d("NoteDetailViewModel", "Has image markers: ${content.contains("[[IMAGE:")}")

        viewModelScope.launch {
            _isLoading.value = true
            try {
                val currentNote = _note.value
                if (currentNote != null) {
                    // 更新现有笔记
                    val updatedNote = currentNote.copy(
                        title = title,
                        content = content,
                        updatedAt = Clock.System.now(),
                        hasReminder = currentNote.hasReminder,
                        reminderTime = currentNote.reminderTime
                    )
                    android.util.Log.d("NoteDetailViewModel", "Updating existing note with ID: ${currentNote.id}")
                    noteRepository.updateNote(updatedNote)
                    android.util.Log.d("NoteDetailViewModel", "Note updated in repository")
                    // 立刻同步到界面（用于刷新顶部“最后修改时间”等）
                    _note.value = updatedNote
                    android.util.Log.d("NoteDetailViewModel", "Updated note set to LiveData")
                } else {
                    // 创建新笔记
                    val newNote = Note(
                        title = title,
                        content = content,
                        hasReminder = false,
                        reminderTime = null,
                        createdAt = Clock.System.now(),
                        updatedAt = Clock.System.now()
                    )
                    android.util.Log.d("NoteDetailViewModel", "Creating new note")
                    val newId = noteRepository.insertNote(newNote)
                    android.util.Log.d("NoteDetailViewModel", "New note created with ID: $newId")
                    val createdNote = newNote.copy(id = newId)
                    _note.value = createdNote
                    android.util.Log.d("NoteDetailViewModel", "New note set to LiveData")
                    // 可选：更新路由参数，后续返回或刷新时使用
                    savedStateHandle["noteId"] = newId
                    android.util.Log.d("NoteDetailViewModel", "Saved noteId to savedStateHandle: $newId")
                }
            } catch (e: Exception) {
                android.util.Log.e("NoteDetailViewModel", "Error saving note", e)
                _errorMessage.value = "Failed to save note"
            } finally {
                _isLoading.value = false
                android.util.Log.d("NoteDetailViewModel", "=== ViewModel SAVE DEBUG END ===")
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

    /**
     * 在离开编辑页时触发时间检测，展示确认对话框并根据选择设置提醒
     */
    fun detectTimeOnExit(currentContent: String) {
        // 检查智能提醒功能是否启用
        if (!settingsRepository.settings.value.isSmartRemindersEnabled) {
            _detectedTimes.value = emptyList()
            _showReminderDialog.value = false
            return
        }

        val note = _note.value
        val parsedTimes = timeParserService.parseTimeReferences(currentContent)
        val top = parsedTimes.maxByOrNull { it.confidence }

        // 没有检测到时间 -> 不弹窗
        if (top == null) {
            _detectedTimes.value = emptyList()
            _showReminderDialog.value = false
            return
        }

        // 已有提醒且时间未变化 -> 不弹窗
        if (note?.hasReminder == true && note.reminderTime == top.instant) {
            _detectedTimes.value = emptyList()
            _showReminderDialog.value = false
            return
        }

        // 无提醒或提醒时间发生变化 -> 弹窗
        _detectedTimes.value = parsedTimes
        _showReminderDialog.value = true
    }

    /**
     * 用户确认后设置提醒（选择置信度最高的一项），同时调度通知
     */
    fun confirmAndSetReminder(title: String?, content: String) {
        // 检查智能提醒功能是否启用
        if (!settingsRepository.settings.value.isSmartRemindersEnabled) {
            _showReminderDialog.value = false
            return
        }

        val parsedTimes = timeParserService.parseTimeReferences(content)
        val newInstant = parsedTimes.maxByOrNull { it.confidence }?.instant
        val currentNote = _note.value
        if (newInstant != null && currentNote != null) {
            // 若已有不同的提醒时间，先取消旧的
            val oldInstant = currentNote.reminderTime
            if (oldInstant != null && oldInstant != newInstant) {
                ReminderScheduler.cancel(appContext, currentNote.id, oldInstant)
            }

            val updated = currentNote.copy(
                hasReminder = true,
                reminderTime = newInstant,
                updatedAt = Clock.System.now()
            )
            viewModelScope.launch { noteRepository.updateNote(updated) }
            _note.value = updated
            val preview = (content.take(50)).ifEmpty { title ?: "" }
            ReminderScheduler.schedule(appContext, currentNote.id, newInstant, title, preview)
        }
        _showReminderDialog.value = false
    }

    fun clearError() {
        _errorMessage.value = null
    }
}