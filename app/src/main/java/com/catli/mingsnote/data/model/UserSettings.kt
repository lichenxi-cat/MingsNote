package com.catli.mingsnote.data.model

/**
 * 用户设置数据类
 */
data class UserSettings(
    val isScreenshotTriggerEnabled: Boolean = true,
    val isClipboardTriggerEnabled: Boolean = true,
    val isConfirmationEnabled: Boolean = false, // 每次询问选项
    val language: String = "system" // "zh", "en", "system"
)