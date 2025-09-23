package com.catli.mingsnote.base

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.res.Configuration
import com.catli.mingsnote.utils.LocaleHelper
import com.catli.mingsnote.constants.PreferencesConstants

/**
 * Base AccessibilityService that handles language configuration
 * 无障碍服务基类，处理语言配置
 */
abstract class BaseAccessibilityService : AccessibilityService() {

    /**
     * 重写 attachBaseContext 以应用语言设置
     */
    override fun attachBaseContext(newBase: Context) {
        val prefs = newBase.getSharedPreferences(PreferencesConstants.PREFS_NAME, Context.MODE_PRIVATE)
        val languageCode = prefs.getString(PreferencesConstants.KEY_LANGUAGE_CODE, PreferencesConstants.DEFAULT_LANGUAGE)
            ?: PreferencesConstants.DEFAULT_LANGUAGE
        super.attachBaseContext(LocaleHelper.wrap(newBase, languageCode))
    }

    /**
     * 处理配置变更（包括语言变更）
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // 重新应用语言设置
        val prefs = getSharedPreferences(PreferencesConstants.PREFS_NAME, Context.MODE_PRIVATE)
        val languageCode = prefs.getString(PreferencesConstants.KEY_LANGUAGE_CODE, PreferencesConstants.DEFAULT_LANGUAGE)
            ?: PreferencesConstants.DEFAULT_LANGUAGE
        LocaleHelper.setLocale(this, languageCode)
    }
}