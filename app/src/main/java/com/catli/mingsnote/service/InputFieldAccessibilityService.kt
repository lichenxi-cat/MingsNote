package com.catli.mingsnote.service

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import java.io.File
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.catli.mingsnote.data.repository.NoteRepository
import com.catli.mingsnote.data.repository.SettingsRepository
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.*

/**
 * 简化的辅助功能服务
 * 只负责监听截图事件，通过 ContentCaptureHandler 处理内容捕获
 * 注意：为了保护用户隐私，不监听任何实时文本输入或变化事件
 */
open class InputFieldAccessibilityService : AccessibilityService() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ServiceEntryPoint {
        fun noteRepository(): NoteRepository
        fun timeParserService(): TimeParserService
        fun settingsRepository(): SettingsRepository
        fun contentCaptureHandler(): ContentCaptureHandler
    }

    private lateinit var settingsRepository: SettingsRepository
    private lateinit var contentCaptureHandler: ContentCaptureHandler

    private val serviceScope = CoroutineScope(
        Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Coroutine exception", throwable)
        }
    )
    private val screenshotFileObservers: MutableList<FileObserver> = mutableListOf()
    private var lastScreenshotTime = 0L

    companion object {
        private const val TAG = "InputFieldService"
    }

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "=== InputFieldAccessibilityService Created ===")

        // 尝试获取Hilt依赖
        try {
            val entryPoint = EntryPointAccessors.fromApplication(
                applicationContext,
                ServiceEntryPoint::class.java
            )
            settingsRepository = entryPoint.settingsRepository()
            contentCaptureHandler = entryPoint.contentCaptureHandler()
            Log.i(TAG, "Hilt dependencies injected successfully")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to inject Hilt dependencies", e)
            // 依赖注入失败，服务无法正常工作
            return
        }

        Log.i(TAG, "Service initialization completed")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "=== InputFieldAccessibilityService Connected ===")

        // 检查基本权限
        checkBasicPermissions()

        // 注册截图监听器
        registerScreenshotObserver()

        Log.i(TAG, "✅ Service fully operational")
    }

    /**
     * 检查基本权限
     */
    private fun checkBasicPermissions() {
        try {
            val rootNode = rootInActiveWindow
            if (rootNode != null) {
                Log.i(TAG, "✓ Accessibility permissions granted")
                rootNode.recycle()
            } else {
                Log.w(TAG, "⚠️ No accessibility node available")
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Accessibility permission check failed", e)
        }
    }


    /**
     * 注册截图监听器
     */
    private fun registerScreenshotObserver() {
        try {
            // 常见的截图路径，包括 sdcard 和各种存储位置
            val screenshotPaths = listOf(
                "/storage/emulated/0/Pictures/Screenshots",
                "/storage/emulated/0/DCIM/Screenshots",
                "/storage/emulated/0/Pictures",
                "/storage/emulated/0/DCIM/Camera",
                "/sdcard/Pictures/Screenshots",
                "/sdcard/DCIM/Screenshots",
                "/sdcard/Pictures",
                "/sdcard/DCIM/Camera",
                "/storage/sdcard0/Pictures/Screenshots",
                "/storage/sdcard0/DCIM/Screenshots",
                "/mnt/sdcard/Pictures/Screenshots",
                "/mnt/sdcard/DCIM/Screenshots",
                "/storage/emulated/legacy/Pictures/Screenshots",
                "/storage/emulated/legacy/DCIM/Screenshots"
            )

            var pathsRegistered = 0

            screenshotPaths.forEach { path ->
                val directory = File(path)
                if (directory.exists() && directory.canRead()) {
                    setupFileObserver(path)
                    pathsRegistered++
                }
            }

            if (pathsRegistered == 0) {
                Log.w(TAG, "⚠️ No screenshot paths could be monitored!")
            } else {
                Log.i(TAG, "✅ Total paths monitored: $pathsRegistered")
            }

        } catch (e: Exception) {
            Log.e(TAG, "Failed to register screenshot observer", e)
        }
    }

    /**
     * 设置文件观察者
     */
    private fun setupFileObserver(path: String) {
        val fileObserver = object : FileObserver(path, FileObserver.CREATE or FileObserver.MOVED_TO or FileObserver.CLOSE_WRITE) {
            override fun onEvent(event: Int, fileName: String?) {
                if (fileName != null) {
                    handleFileEvent(event, fileName, path)
                }
            }
        }

        fileObserver.startWatching()
        screenshotFileObservers.add(fileObserver)
    }

    /**
     * 处理文件事件
     */
    private fun handleFileEvent(event: Int, fileName: String, watchedPath: String) {
        val eventName = when (event) {
            FileObserver.CREATE -> "CREATE"
            FileObserver.MOVED_TO -> "MOVED_TO"
            FileObserver.CLOSE_WRITE -> "CLOSE_WRITE"
            else -> "UNKNOWN($event)"
        }

        // 只处理图片文件，减少日志噪音
        if (fileName.endsWith(".jpg") || fileName.endsWith(".png") || fileName.endsWith(".jpeg")) {
            if (isScreenshotFileName(fileName)) {
                Log.i(TAG, "🎯 Screenshot detected: $fileName")
                handleScreenshotTrigger()
            }
        }
    }

    /**
     * 判断是否为截图文件名
     * 支持各种厂商的截图命名模式
     */
    private fun isScreenshotFileName(fileName: String): Boolean {
        val lowerName = fileName.lowercase()

        // 常见的截图关键词
        val screenshotKeywords = listOf(
            "screenshot", "screen", "屏幕截图", "截图", "截屏",
            "capture", "snap", "shot"
        )

        // 检查是否包含截图关键词
        if (screenshotKeywords.any { lowerName.contains(it) }) {
            return true
        }

        // 检查特定的命名模式
        val patterns = listOf(
            // 标准格式：IMG_20231222_143052.jpg
            Regex("img_\\d{8}_\\d{6}.*\\.(jpg|png|jpeg)$"),
            // 小米格式：Screenshot_2023-12-22-14-30-52-123.png
            Regex("screenshot_\\d{4}-\\d{2}-\\d{2}-\\d{2}-\\d{2}-\\d{2}.*\\.(jpg|png|jpeg)$"),
            // 华为格式：Screenshot_20231222_143052.jpg
            Regex("screenshot_\\d{8}_\\d{6}.*\\.(jpg|png|jpeg)$"),
            // 其他常见格式
            Regex("snap_\\d+.*\\.(jpg|png|jpeg)$"),
            Regex("capture_\\d+.*\\.(jpg|png|jpeg)$")
        )

        patterns.forEach { pattern ->
            if (lowerName.matches(pattern)) {
                return true
            }
        }

        return false
    }

    /**
     * 处理截图触发事件
     * 简化版本：只检查设置并通过 ContentCaptureHandler 处理
     */
    private fun handleScreenshotTrigger() {
        // 检查截图触发是否启用
        if (::settingsRepository.isInitialized) {
            val settings = settingsRepository.settings.value
            if (!settings.isScreenshotTriggerEnabled) {
                Log.d(TAG, "⏭️ Screenshot trigger is disabled")
                return
            }
        }

        val currentTime = System.currentTimeMillis()

        // 防止重复触发（1秒内只处理一次截图事件）
        if (currentTime - lastScreenshotTime < 1000) {
            Log.d(TAG, "⏭️ Skipping duplicate screenshot event (${currentTime - lastScreenshotTime}ms ago)")
            return
        }

        lastScreenshotTime = currentTime
        Log.i(TAG, "🎯 Processing screenshot event...")

        // 延迟一下，等待UI稳定（避免截图瞬间的界面切换）
        Handler(Looper.getMainLooper()).postDelayed({
            Log.i(TAG, "🔄 Delayed capture attempt...")
            attemptScreenshotCapture()
        }, 500) // 延迟500ms
    }

    /**
     * 尝试从当前活动的输入框中捕获文本
     * 简化版本：只捕获焦点输入框的文本，通过 ContentCaptureHandler 处理
     */
    private fun attemptScreenshotCapture() {
        try {
            Log.i(TAG, "🔍 Searching for active input field...")

            val rootNode = rootInActiveWindow
            if (rootNode == null) {
                Log.w(TAG, "❌ No root window available")
                return
            }

            Log.d(TAG, "📱 Root window info: package=${rootNode.packageName}, class=${rootNode.className}")

            val focusedNode = rootNode.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focusedNode != null) {
                val text = focusedNode.text?.toString()?.trim()
                Log.d(TAG, "🎯 Found focused node: class=${focusedNode.className}, text='${text?.take(30)}', isEditable=${focusedNode.isEditable}")

                if (!text.isNullOrEmpty() && text.length >= 1) {
                    Log.i(TAG, "✅ Found focused input text: ${text.take(50)}...")

                    // 检查依赖是否可用
                    if (!::contentCaptureHandler.isInitialized) {
                        Log.e(TAG, "❌ ContentCaptureHandler not available")
                        rootNode.recycle()
                        focusedNode.recycle()
                        return
                    }

                    // 使用 ContentCaptureHandler 处理捕获的内容
                    val triggerInfo = TriggerInfo(
                        content = text,
                        source = "screenshot",
                        needsConfirmation = settingsRepository.settings.value.isConfirmationEnabled
                    )

                    contentCaptureHandler.handleCapturedContent(triggerInfo)
                    rootNode.recycle()
                    focusedNode.recycle()
                    return
                } else {
                    Log.d(TAG, "❌ Text too short or empty: length=${text?.length}, text='$text'")
                }
            } else {
                Log.d(TAG, "🔍 No focused input node found")
            }

            rootNode.recycle()
            Log.d(TAG, "❌ No suitable input text found")

        } catch (e: Exception) {
            Log.e(TAG, "Failed to capture screenshot text", e)
        }
    }


    /**
     * 辅助功能事件监听
     * 注意：为了保护用户隐私，我们不监听任何文本输入或变化事件
     * 所有文本捕获都通过截图触发（FileObserver）或剪贴板触发（集成在此服务中）
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                // 只是为了保持辅助服务活跃，不处理任何文本内容
                // 这确保了服务不会被系统回收
            }
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "=== InputFieldAccessibilityService Interrupted ===")
        Log.w(TAG, "This may indicate the service was disabled or crashed")
    }

    override fun onDestroy() {
        super.onDestroy()

        // 取消所有协程任务
        serviceScope.cancel("Service is being destroyed")


        // 停止所有文件观察者
        screenshotFileObservers.forEach { observer ->
            try {
                observer.stopWatching()
                Log.d(TAG, "FileObserver stopped")
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping FileObserver", e)
            }
        }
        screenshotFileObservers.clear()

        // 确保所有协程已结束
        runBlocking {
            serviceScope.coroutineContext[Job]?.children?.forEach { it.join() }
        }

        Log.d(TAG, "Service destroyed and all resources cleaned up")
    }
}