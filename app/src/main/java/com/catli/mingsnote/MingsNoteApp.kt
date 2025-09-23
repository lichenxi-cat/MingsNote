package com.catli.mingsnote

import android.app.Application
import android.content.Context
import com.catli.mingsnote.utils.LocaleHelper
import com.catli.mingsnote.constants.PreferencesConstants
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class MingsNoteApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // 初始化默认语言
        val prefs = getSharedPreferences(PreferencesConstants.PREFS_NAME, Context.MODE_PRIVATE)
        val languageCode = prefs.getString(PreferencesConstants.KEY_LANGUAGE_CODE, PreferencesConstants.DEFAULT_LANGUAGE) ?: PreferencesConstants.DEFAULT_LANGUAGE
        LocaleHelper.setLocale(this, languageCode)
    }
}