package com.catli.mingsnote.utils

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * 应用内语言切换帮助类
 */
object LocaleHelper {

    /**
     * 设置应用语言
     * @param context 上下文
     * @param languageCode 语言代码 ("zh" 或 "en")
     * @return 应用了新语言设置的上下文
     */
    fun setLocale(context: Context, languageCode: String): Context {
        val locale = when (languageCode) {
            "en" -> Locale.ENGLISH
            "zh" -> Locale.CHINESE
            else -> Locale.CHINESE // 默认中文
        }

        Locale.setDefault(locale)

        val config = Configuration(context.resources.configuration)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocale(locale)
            config.setLocales(LocaleList(locale))
        } else {
            @Suppress("DEPRECATION")
            config.locale = locale
        }

        return context.createConfigurationContext(config)
    }

    /**
     * 包装上下文以应用指定语言
     * @param context 原始上下文
     * @param languageCode 语言代码
     * @return 包装后的上下文
     */
    fun wrap(context: Context, languageCode: String): Context {
        return setLocale(context, languageCode)
    }

    /**
     * 获取语言显示名称
     * @param languageCode 语言代码
     * @return 语言显示名称
     */
    fun getLanguageDisplayName(languageCode: String): String {
        return when (languageCode) {
            "zh" -> "中文"
            "en" -> "English"
            else -> "中文"
        }
    }
}