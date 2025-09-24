package com.catli.mingsnote.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.catli.mingsnote.data.model.UserSettings
import com.catli.mingsnote.constants.PreferencesConstants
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
        context.getSharedPreferences(PreferencesConstants.PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()


    fun getLastClipboardTimestamp(): Long =
        sharedPreferences.getLong(PreferencesConstants.KEY_LAST_CLIPBOARD_TS, -1L)

    fun getLastClipboardSignature(): String? =
        sharedPreferences.getString(PreferencesConstants.KEY_LAST_CLIPBOARD_SIG, null)

    fun markClipboardProcessed(timestamp: Long?, signature: String?) {
        sharedPreferences.edit().apply {
            if (timestamp != null) putLong(PreferencesConstants.KEY_LAST_CLIPBOARD_TS, timestamp)
            if (signature != null) putString(PreferencesConstants.KEY_LAST_CLIPBOARD_SIG, signature)
            apply()
        }
    }

    private fun loadSettings(): UserSettings {
        return UserSettings(
            isScreenshotTriggerEnabled = sharedPreferences.getBoolean(PreferencesConstants.KEY_SCREENSHOT_TRIGGER_ENABLED, PreferencesConstants.DEFAULT_SCREENSHOT_TRIGGER),
            isClipboardTriggerEnabled = sharedPreferences.getBoolean(PreferencesConstants.KEY_CLIPBOARD_TRIGGER_ENABLED, PreferencesConstants.DEFAULT_CLIPBOARD_TRIGGER),
            isConfirmationEnabled = sharedPreferences.getBoolean(PreferencesConstants.KEY_ASK_BEFORE_SAVING, PreferencesConstants.DEFAULT_ASK_BEFORE_SAVING),
            isSmartRemindersEnabled = sharedPreferences.getBoolean(PreferencesConstants.KEY_SMART_REMINDERS_ENABLED, PreferencesConstants.DEFAULT_SMART_REMINDERS),
            languageCode = sharedPreferences.getString(PreferencesConstants.KEY_LANGUAGE_CODE, PreferencesConstants.DEFAULT_LANGUAGE) ?: PreferencesConstants.DEFAULT_LANGUAGE
        )
    }

    fun updateSettings(settings: UserSettings) {
        sharedPreferences.edit().apply {
            putBoolean(PreferencesConstants.KEY_SCREENSHOT_TRIGGER_ENABLED, settings.isScreenshotTriggerEnabled)
            putBoolean(PreferencesConstants.KEY_CLIPBOARD_TRIGGER_ENABLED, settings.isClipboardTriggerEnabled)
            putBoolean(PreferencesConstants.KEY_ASK_BEFORE_SAVING, settings.isConfirmationEnabled)
            putBoolean(PreferencesConstants.KEY_SMART_REMINDERS_ENABLED, settings.isSmartRemindersEnabled)
            putString(PreferencesConstants.KEY_LANGUAGE_CODE, settings.languageCode)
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

    fun updateLanguage(languageCode: String) {
        updateSettings(_settings.value.copy(languageCode = languageCode))
    }

    fun updateSmartReminders(enabled: Boolean) {
        updateSettings(_settings.value.copy(isSmartRemindersEnabled = enabled))
    }
}