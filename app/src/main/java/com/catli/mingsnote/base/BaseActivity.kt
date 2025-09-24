package com.catli.mingsnote.base

import android.content.Context
import androidx.activity.ComponentActivity
import com.catli.mingsnote.utils.LocaleHelper
import com.catli.mingsnote.constants.PreferencesConstants

/**
 * Base Activity that handles common functionality for all activities
 * 所有 Activity 的基类，处理通用功能
 */
abstract class BaseActivity : ComponentActivity() {

    /**
     * 重写 attachBaseContext 以应用语言设置
     * 这确保了所有继承自 BaseActivity 的活动都会自动应用正确的语言
     */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapWithSavedLanguage(newBase))
    }
}