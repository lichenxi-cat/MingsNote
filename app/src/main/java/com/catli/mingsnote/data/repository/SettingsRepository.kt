package com.catli.mingsnote.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.catli.mingsnote.data.model.UserSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val sharedPreferences: SharedPreferences =
        context.getSharedPreferences("user_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    // Last processed clipboard timestamp/content signature
    private val KEY_LAST_CLIPBOARD_TS = "last_clipboard_ts"
    private val KEY_LAST_CLIPBOARD_SIG = "last_clipboard_sig"

    fun getLastClipboardTimestamp(): Long =
        sharedPreferences.getLong(KEY_LAST_CLIPBOARD_TS, -1L)

    fun getLastClipboardSignature(): String? =
        sharedPreferences.getString(KEY_LAST_CLIPBOARD_SIG, null)

    fun markClipboardProcessed(timestamp: Long?, signature: String?) {
        sharedPreferences.edit().apply {
            if (timestamp != null) putLong(KEY_LAST_CLIPBOARD_TS, timestamp)
            if (signature != null) putString(KEY_LAST_CLIPBOARD_SIG, signature)
            apply()
        }
    }

    private fun loadSettings(): UserSettings {
        return UserSettings(
            isScreenshotTriggerEnabled = sharedPreferences.getBoolean("screenshot_trigger", true),
            isClipboardTriggerEnabled = sharedPreferences.getBoolean("clipboard_trigger", true),
            isConfirmationEnabled = sharedPreferences.getBoolean("confirmation_enabled", false),
            language = sharedPreferences.getString("language", "system") ?: "system"
        )
    }

    fun updateSettings(settings: UserSettings) {
        sharedPreferences.edit().apply {
            putBoolean("screenshot_trigger", settings.isScreenshotTriggerEnabled)
            putBoolean("clipboard_trigger", settings.isClipboardTriggerEnabled)
            putBoolean("confirmation_enabled", settings.isConfirmationEnabled)
            putString("language", settings.language)
            apply()
        }
        _settings.value = settings
    }

    fun updateScreenshotTrigger(enabled: Boolean) {
        updateSettings(_settings.value.copy(isScreenshotTriggerEnabled = enabled))
    }

    fun updateClipboardTrigger(enabled: Boolean) {
        updateSettings(_settings.value.copy(isClipboardTriggerEnabled = enabled))
    }

    fun updateConfirmation(enabled: Boolean) {
        updateSettings(_settings.value.copy(isConfirmationEnabled = enabled))
    }

    fun updateLanguage(language: String) {
        updateSettings(_settings.value.copy(language = language))
    }
}