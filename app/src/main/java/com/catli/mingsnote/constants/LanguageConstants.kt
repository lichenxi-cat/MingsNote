package com.catli.mingsnote.constants

/**
 * 语言设置相关常量
 * 统一管理支持的语言代码、显示名称和映射关系
 */
object LanguageConstants {
    // 支持的语言代码
    const val SIMPLIFIED_CHINESE = "zh"
    const val ENGLISH = "en"
    const val TRADITIONAL_CHINESE = "zh-TW"

    // 默认语言（从 PreferencesConstants 移过来）
    const val DEFAULT_LANGUAGE = SIMPLIFIED_CHINESE

    // 语言切换相关配置
    const val LANGUAGE_SWITCH_DELAY_MS = 100L

    /**
     * 支持的语言列表，包含语言代码和对应的显示名称
     * 用于 UI 组件中的语言选择
     */
    val SUPPORTED_LANGUAGES = listOf(
        SIMPLIFIED_CHINESE to "简体中文",
        ENGLISH to "English",
        TRADITIONAL_CHINESE to "繁體中文"
    )

    /**
     * 根据语言代码获取显示名称
     * @param languageCode 语言代码
     * @return 语言显示名称，如果不支持则返回默认语言显示名称
     */
    fun getDisplayName(languageCode: String): String {
        return SUPPORTED_LANGUAGES.find { it.first == languageCode }?.second
            ?: "简体中文" // 默认显示简体中文
    }
}