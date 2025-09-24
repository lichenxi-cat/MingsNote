package com.catli.mingsnote.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.catli.mingsnote.data.model.UserSettings
import com.catli.mingsnote.data.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    companion object {
        private const val TAG = "SettingsViewModel"
    }

    val settings: StateFlow<UserSettings> = settingsRepository.settings

    // 错误状态管理
    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private fun clearError() {
        _errorMessage.value = null
    }

    fun updateScreenshotTrigger(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateScreenshotTrigger(enabled)
        }
    }

    fun updateClipboardTrigger(enabled: Boolean) {
        viewModelScope.launch {
            try {
                clearError()

                // 直接更新设置，不启动实时监听服务
                // 剪贴板检测将在应用切换到前台时执行
                settingsRepository.updateClipboardTrigger(enabled)
                Log.d(TAG, "Clipboard trigger updated to: $enabled")

            } catch (e: Exception) {
                Log.e(TAG, "Failed to update clipboard trigger", e)
                _errorMessage.value = "剪贴板设置更新失败：${e.localizedMessage}"
            }
        }
    }

    fun updateConfirmation(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateConfirmation(enabled)
        }
    }

    fun updateLanguage(languageCode: String) {
        viewModelScope.launch {
            settingsRepository.updateLanguage(languageCode)
        }
    }

    fun updateSmartReminders(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateSmartReminders(enabled)
        }
    }

    /**
     * 清除错误消息
     */
    fun clearErrorMessage() {
        clearError()
    }
}