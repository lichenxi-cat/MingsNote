package com.catli.mingsnote.utils

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import com.catli.mingsnote.constants.LanguageConstants
import com.catli.mingsnote.constants.PreferencesConstants
import java.util.Locale

/**
 * 应用内语言切换帮助类
 */
object LocaleHelper {

    /**
     * 设置应用语言
     * @param context 上下文
     * @param languageCode 语言代码 ("zh"、"en" 或 "zh-TW")
     * @return 应用了新语言设置的上下文
     */
    fun setLocale(context: Context, languageCode: String): Context {
        val locale = when (languageCode) {
            LanguageConstants.ENGLISH -> Locale.ENGLISH
            LanguageConstants.SIMPLIFIED_CHINESE -> Locale.SIMPLIFIED_CHINESE
            LanguageConstants.TRADITIONAL_CHINESE -> Locale.Builder().setLanguage("zh").setRegion("TW").build() // 明确指定地区码
            else -> Locale.SIMPLIFIED_CHINESE // 默认简体中文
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
     * 为 Context 应用保存的语言设置
     * 统一处理所有组件的语言配置，避免重复代码
     * @param context 原始上下文
     * @return 应用了保存语言设置的上下文
     */
    fun wrapWithSavedLanguage(context: Context): Context {
        val prefs = context.getSharedPreferences(PreferencesConstants.PREFS_NAME, Context.MODE_PRIVATE)
        val languageCode = prefs.getString(PreferencesConstants.KEY_LANGUAGE_CODE, PreferencesConstants.DEFAULT_LANGUAGE)
            ?: PreferencesConstants.DEFAULT_LANGUAGE
        return wrap(context, languageCode)
    }

}