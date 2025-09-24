package com.catli.mingsnote.data.model

import com.catli.mingsnote.constants.LanguageConstants

/**
 * 用户设置数据类
 */
data class UserSettings(
    val isScreenshotTriggerEnabled: Boolean = true,
    val isClipboardTriggerEnabled: Boolean = true,
    val isConfirmationEnabled: Boolean = false, // 每次询问选项
    val isSmartRemindersEnabled: Boolean = true, // 智能提醒功能
    val languageCode: String = LanguageConstants.DEFAULT_LANGUAGE // 默认语言，支持 "zh"、"en"、"zh-TW"
)