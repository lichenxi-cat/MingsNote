package com.google.android.accessibility.selecttospeak

import android.util.Log
import com.catli.mingsnote.service.InputFieldAccessibilityService

/**
 * 伪装成Google SelectToSpeak服务，用于绕过微信等应用对第三方无障碍服务的限制
 *
 * 技术原理：
 * - 微信8.0.52+会检测第三方无障碍服务并进行节点混淆
 * - 但对系统级服务（如Google SelectToSpeak）的限制较少
 * - 通过使用系统服务的包名和类名来绕过检测
 *
 * 实现方式：直接继承现有的InputFieldAccessibilityService，只是换个包名和类名
 */
class SelectToSpeakService : InputFieldAccessibilityService() {

    companion object {
        private const val TAG = "SelectToSpeakService"
    }

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "=== Disguised SelectToSpeakService Created ===")
        Log.i(TAG, "Masquerading as com.google.android.accessibility.selecttospeak.SelectToSpeakService")
        Log.i(TAG, "This should bypass WeChat's accessibility service restrictions")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "=== Disguised SelectToSpeakService Connected ===")
        Log.i(TAG, "Using Google SelectToSpeak package name to access WeChat input fields")
    }

    override fun onInterrupt() {
        Log.w(TAG, "=== Disguised SelectToSpeakService Interrupted ===")
        super.onInterrupt()
    }

    override fun onDestroy() {
        Log.i(TAG, "=== Disguised SelectToSpeakService Destroyed ===")
        super.onDestroy()
    }
}