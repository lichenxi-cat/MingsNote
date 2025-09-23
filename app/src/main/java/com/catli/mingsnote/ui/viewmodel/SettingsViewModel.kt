package com.catli.mingsnote.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.catli.mingsnote.data.model.UserSettings
import com.catli.mingsnote.data.repository.SettingsRepository
import com.catli.mingsnote.service.ClipboardMonitorService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val settings: StateFlow<UserSettings> = settingsRepository.settings

    fun updateScreenshotTrigger(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateScreenshotTrigger(enabled)
        }
    }

    fun updateClipboardTrigger(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateClipboardTrigger(enabled)

            // 根据设置启动或停止剪贴板监控服务
            if (enabled) {
                ClipboardMonitorService.start(context)
            } else {
                ClipboardMonitorService.stop(context)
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
}