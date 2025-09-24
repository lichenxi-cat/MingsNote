package com.catli.mingsnote.constants

/**
 * SharedPreferences 相关常量
 * 集中管理所有 SharedPreferences 键名，避免硬编码
 */
object PreferencesConstants {
    // SharedPreferences 文件名
    const val PREFS_NAME = "user_settings"

    // 语言设置
    const val KEY_LANGUAGE_CODE = "language_code"
    const val DEFAULT_LANGUAGE = LanguageConstants.DEFAULT_LANGUAGE

    // 触发器设置
    const val KEY_SCREENSHOT_TRIGGER_ENABLED = "screenshot_trigger_enabled"
    const val KEY_CLIPBOARD_TRIGGER_ENABLED = "clipboard_trigger_enabled"

    // 确认设置
    const val KEY_ASK_BEFORE_SAVING = "ask_before_saving"

    // 智能提醒设置
    const val KEY_SMART_REMINDERS_ENABLED = "smart_reminders_enabled"

    // 默认值
    const val DEFAULT_SCREENSHOT_TRIGGER = true
    const val DEFAULT_CLIPBOARD_TRIGGER = false
    const val DEFAULT_ASK_BEFORE_SAVING = true
    const val DEFAULT_SMART_REMINDERS = true

    // 剪贴板处理相关
    const val KEY_LAST_CLIPBOARD_TS = "last_clipboard_ts"
    const val KEY_LAST_CLIPBOARD_SIG = "last_clipboard_sig"
}