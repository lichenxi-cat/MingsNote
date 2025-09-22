package com.catli.mingsnote.service

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import com.catli.mingsnote.MainActivity
import com.catli.mingsnote.R
import com.catli.mingsnote.data.model.Note
import com.catli.mingsnote.data.repository.NoteRepository
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.*
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.toJavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Collections

/**
 * 直接从输入框获取文本
 * 这个服务监听截图事件，然后直接读取当前屏幕上的输入框内容
 */
class InputFieldAccessibilityService : AccessibilityService() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ServiceEntryPoint {
        fun noteRepository(): NoteRepository
        fun timeParserService(): TimeParserService
    }

    private lateinit var noteRepository: NoteRepository
    private lateinit var timeParserService: TimeParserService

    private val serviceScope = CoroutineScope(
        Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Coroutine exception", throwable)
        }
    )
    private var contentObserver: ContentObserver? = null
    private var lastCacheCleanupTime = System.currentTimeMillis()

    // 改进的缓存管理机制
    private val capturedTextCache = Collections.synchronizedMap(
        object : LinkedHashMap<String, Long>(100, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, Long>): Boolean {
                return size > 100
            }
        }
    )

    companion object {
        private const val TAG = "InputFieldService"
        private const val DEBOUNCE_TIME = 2000L // 2秒内相同文本不重复保存
        private const val MIN_TEXT_LENGTH = 5 // 最小文本长度
        private const val REMINDER_CHANNEL_ID = "reminder_suggestions"
        private const val MAX_TRAVERSAL_DEPTH = 20 // 最大递归深度
        private const val CACHE_CLEANUP_INTERVAL = 30000L // 缓存清理间隔
        private const val MAX_RETRY_COUNT = 3 // 最大重试次数
        private const val BASE_RETRY_DELAY = 500L // 基础重试延迟（毫秒）
    }

    override fun onCreate() {
        super.onCreate()
        // 使用EntryPoint正确获取依赖
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            ServiceEntryPoint::class.java
        )
        noteRepository = entryPoint.noteRepository()
        timeParserService = entryPoint.timeParserService()

        // 创建通知渠道
        createNotificationChannel()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.d(TAG, "Input field capture service connected")

        // 注册截图监听器
        registerScreenshotObserver()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                REMINDER_CHANNEL_ID,
                "Reminder Suggestions",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications for suggesting reminders based on captured text"
            }

            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    // 监听截图事件作为触发器
    private fun registerScreenshotObserver() {
        contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                super.onChange(selfChange, uri)
                uri?.let {
                    if (isScreenshot(it)) {
                        Log.d(TAG, "Screenshot detected, capturing input fields")
                        // 截图时捕获当前屏幕上的输入框文本
                        captureAllInputFields()
                    }
                }
            }
        }

        contentResolver.registerContentObserver(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            true,
            contentObserver!!
        )
    }

    private fun isScreenshot(uri: Uri): Boolean {
        return try {
            val projection = arrayOf(MediaStore.Images.Media.DISPLAY_NAME)
            contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val fileName = cursor.getString(0)?.lowercase() ?: ""
                    fileName.contains("screenshot") || fileName.contains("截图") || fileName.contains("截屏")
                } else {
                    false
                }
            } ?: false
        } catch (e: Exception) {
            Log.e(TAG, "Error checking screenshot", e)
            false
        }
    }

    /**
     * 核心方法：直接从AccessibilityNodeInfo获取输入框文本
     * 使用提取的重试机制
     */
    private fun captureAllInputFields() {
        executeWithRetry { attemptCaptureInputFields() }
    }

    /**
     * 执行带重试机制的操作
     * @param maxRetries 最大重试次数
     * @param baseDelay 基础延迟时间（毫秒）
     * @param action 要执行的操作，返回true表示成功
     */
    private fun executeWithRetry(
        maxRetries: Int = MAX_RETRY_COUNT,
        baseDelay: Long = BASE_RETRY_DELAY,
        retryCount: Int = 0,
        action: () -> Boolean
    ) {
        if (!action()) {
            if (retryCount < maxRetries) {
                val delay = baseDelay * (retryCount + 1) // 递增延迟：500ms, 1000ms, 1500ms
                Log.w(TAG, "Operation failed, retry ${retryCount + 1}/$maxRetries after ${delay}ms")
                Handler(Looper.getMainLooper()).postDelayed({
                    executeWithRetry(maxRetries, baseDelay, retryCount + 1, action)
                }, delay)
            } else {
                Log.e(TAG, "Operation failed after $maxRetries retries")
            }
        }
    }

    /**
     * 尝试捕获输入框内容
     * @return true 表示成功, false 表示需要重试
     */
    private fun attemptCaptureInputFields(): Boolean {
        return try {
            val rootNode = rootInActiveWindow
            if (rootNode != null) {
                val capturedData = CapturedData()
                val appPackage = rootNode.packageName?.toString() ?: "Unknown"

                // 使用安全的遍历方法
                try {
                    traverseNode(rootNode, capturedData)
                } catch (e: Exception) {
                    Log.e(TAG, "Error during node traversal", e)
                    // 继续处理已捕获的数据
                } finally {
                    try {
                        rootNode.recycle()
                    } catch (e: Exception) {
                        Log.e(TAG, "Error recycling root node", e)
                    }
                }

                // 处理捕获的数据
                processCapturedData(capturedData, appPackage)
                true // 操作成功
            } else {
                Log.w(TAG, "Root node is null")
                false // 需要重试
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error in attemptCaptureInputFields", e)
            false // 发生异常，停止重试
        }
    }

    /**
     * 处理捕获的数据
     */
    private fun processCapturedData(capturedData: CapturedData, appPackage: String) {
        capturedData.inputTexts.forEach { text ->
            if (text.length >= MIN_TEXT_LENGTH && shouldSaveText(text)) {
                serviceScope.launch {
                    try {
                        saveToNote(text, appPackage, capturedData.context)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to save note for text: ${text.take(20)}...", e)
                    }
                }
            }
        }
    }

    /**
     * 递归遍历UI节点树（带深度限制和循环检测）
     */
    private fun traverseNode(
        node: AccessibilityNodeInfo,
        data: CapturedData,
        depth: Int = 0,
        visitedNodes: MutableSet<String> = mutableSetOf()
    ) {
        // 深度限制和循环检测
        val nodeId = "${node.className}_${node.hashCode()}"
        if (depth > MAX_TRAVERSAL_DEPTH) {
            Log.w(TAG, "Max traversal depth ($MAX_TRAVERSAL_DEPTH) reached")
            return
        }
        if (visitedNodes.contains(nodeId)) {
            Log.w(TAG, "Circular reference detected for node: $nodeId")
            return
        }
        visitedNodes.add(nodeId)

        // 检查当前节点
        when {
            isInputField(node) && !isPasswordField(node) -> {
                // 这是输入框且不是密码字段，获取文本
                val text = node.text?.toString()
                if (!text.isNullOrBlank() && !isSensitiveContent(text)) {
                    Log.d(TAG, "Found input field text: ${text.take(20)}...") // 只记录前20字符
                    data.inputTexts.add(text)

                    // 获取上下文信息（如输入框的提示文本）
                    // hintText 需要 API 26+
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        node.hintText?.toString()?.let { hint ->
                            data.context += "Hint: $hint\n"
                        }
                    }

                    node.contentDescription?.toString()?.let { desc ->
                        data.context += "Description: $desc\n"
                    }
                }
            }
            isTextView(node) -> {
                // 普通文本视图，可能包含上下文信息
                val text = node.text?.toString()
                if (!text.isNullOrBlank() && text.length < 100) {
                    // 短文本可能是标签或提示
                    data.labels.add(text)
                }
            }
        }

        // 递归遍历子节点（使用安全的错误处理）
        try {
            for (i in 0 until node.childCount) {
                try {
                    val child = node.getChild(i)
                    if (child != null) {
                        traverseNode(child, data, depth + 1, visitedNodes)
                        child.recycle()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error accessing child node at index $i", e)
                    // 继续处理其他子节点
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error during child traversal", e)
        }
    }

    /**
     * 判断节点是否是输入框
     */
    private fun isInputField(node: AccessibilityNodeInfo): Boolean {
        val className = node.className?.toString() ?: return false

        // Android原生输入框
        val nativeEditText = className == "android.widget.EditText" ||
                           className == "android.widget.AutoCompleteTextView" ||
                           className == "android.widget.SearchView\$SearchAutoComplete" ||
                           className == "android.widget.MultiAutoCompleteTextView"

        // WebView中的输入框
        val webInput = node.isEditable && className.contains("WebView")

        // Flutter/React Native等框架的输入框
        val crossPlatform = node.isEditable && node.isFocusable

        // 通过属性判断
        val hasInputAttributes = node.isEditable ||
                                (node.isFocusable && node.text != null)

        return nativeEditText || webInput || crossPlatform || hasInputAttributes
    }

    /**
     * 判断是否是文本视图
     */
    private fun isTextView(node: AccessibilityNodeInfo): Boolean {
        val className = node.className?.toString() ?: return false
        return className.contains("TextView") && !className.contains("EditText")
    }

    /**
     * 判断是否是密码字段
     */
    private fun isPasswordField(node: AccessibilityNodeInfo): Boolean {
        // 检查是否设置了密码标志
        if (node.isPassword) {
            Log.d(TAG, "Skipping password field")
            return true
        }

        // 检查内容描述和提示文本是否包含敏感关键词
        val contentDesc = node.contentDescription?.toString()?.lowercase() ?: ""
        val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()?.lowercase() ?: ""
        } else {
            ""
        }

        val sensitiveKeywords = listOf(
            "password", "密码", "pin", "passcode",
            "cvv", "cvc", "security code", "安全码",
            "credit card", "信用卡", "card number", "卡号"
        )

        for (keyword in sensitiveKeywords) {
            if (contentDesc.contains(keyword) || hintText.contains(keyword)) {
                Log.d(TAG, "Skipping potentially sensitive field: keyword=$keyword")
                return true
            }
        }

        return false
    }

    /**
     * 检查文本内容是否包含敏感信息
     */
    private fun isSensitiveContent(text: String): Boolean {
        // 信用卡号模式（16位数字，可能有空格或连字符）
        val creditCardPattern = Regex("\\b\\d{4}[\\s\\-]?\\d{4}[\\s\\-]?\\d{4}[\\s\\-]?\\d{4}\\b")
        if (creditCardPattern.containsMatchIn(text)) {
            Log.d(TAG, "Detected credit card pattern in text")
            return true
        }

        // 社保号模式（美国SSN格式）
        val ssnPattern = Regex("\\b\\d{3}-\\d{2}-\\d{4}\\b")
        if (ssnPattern.containsMatchIn(text)) {
            Log.d(TAG, "Detected SSN pattern in text")
            return true
        }

        // 身份证号模式（中国大陆18位）
        val idCardPattern = Regex("\\b[1-9]\\d{5}(19|20)\\d{2}((0[1-9])|(1[0-2]))(([0-2][1-9])|10|20|30|31)\\d{3}[0-9Xx]\\b")
        if (idCardPattern.containsMatchIn(text)) {
            Log.d(TAG, "Detected ID card pattern in text")
            return true
        }

        // 银行账号模式（8-20位数字）
        val bankAccountPattern = Regex("\\b\\d{8,20}\\b")
        val possibleBankAccount = bankAccountPattern.findAll(text)
        for (match in possibleBankAccount) {
            // 进一步检查是否可能是银行账号（避免误判普通数字）
            val number = match.value
            if (number.length >= 12 && !number.startsWith("20")) { // 排除年份开头的数字
                Log.d(TAG, "Detected possible bank account number")
                return true
            }
        }

        // 检查文本中是否包含明显的密码模式
        if (text.length in 6..20) {
            val hasUpperCase = text.any { it.isUpperCase() }
            val hasLowerCase = text.any { it.isLowerCase() }
            val hasDigit = text.any { it.isDigit() }
            val hasSpecialChar = text.any { !it.isLetterOrDigit() }

            // 如果包含多种字符类型，可能是密码
            val charTypeCount = listOf(hasUpperCase, hasLowerCase, hasDigit, hasSpecialChar).count { it }
            if (charTypeCount >= 3) {
                Log.d(TAG, "Text matches password pattern")
                return true
            }
        }

        return false
    }

    /**
     * 防止重复保存相同文本（改进的缓存管理）
     */
    private fun shouldSaveText(text: String): Boolean {
        val currentTime = System.currentTimeMillis()

        // 定期清理缓存
        if (currentTime - lastCacheCleanupTime > CACHE_CLEANUP_INTERVAL) {
            cleanupCache(currentTime)
            lastCacheCleanupTime = currentTime
        }

        val lastSaveTime = capturedTextCache[text] ?: 0
        return if (currentTime - lastSaveTime > DEBOUNCE_TIME) {
            capturedTextCache[text] = currentTime
            true
        } else {
            false
        }
    }

    /**
     * 清理过期的缓存条目
     */
    private fun cleanupCache(currentTime: Long) {
        val iterator = capturedTextCache.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            // 清理超过1分钟的缓存
            if (currentTime - entry.value > 60000) {
                iterator.remove()
            }
        }
        Log.d(TAG, "Cache cleanup completed, remaining entries: ${capturedTextCache.size}")
    }

    private suspend fun saveToNote(
        text: String,
        sourceApp: String,
        context: String
    ) {
        try {
            // 解析时间相关内容
            val timeReferences = timeParserService.parseTimeReferences(text)
            val hasReminder = timeReferences.isNotEmpty()
            val reminderTime = timeReferences.firstOrNull()?.instant

            val noteContent = buildString {
                append(text)
                if (context.isNotBlank()) {
                    append("\n\n--- Context ---\n")
                    append(context)
                }
            }

            val note = Note(
                content = noteContent,
                extractedText = text,
                hasReminder = hasReminder,
                reminderTime = reminderTime,
                screenshotPath = "Source: $sourceApp",
                createdAt = Clock.System.now(),
                updatedAt = Clock.System.now()
            )

            val noteId = noteRepository.insertNote(note)
            Log.d(TAG, "Note saved: ID=$noteId, App=$sourceApp")

            if (hasReminder && reminderTime != null) {
                Log.d(TAG, "Time reference detected: ${timeReferences.first().description}")
                showReminderNotification(note.copy(id = noteId), reminderTime)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save note", e)
        }
    }

    /**
     * 显示提醒设置通知
     */
    private fun showReminderNotification(note: Note, reminderTime: Instant) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // 创建设置提醒的Intent
        val setReminderIntent = Intent(this, MainActivity::class.java).apply {
            action = "SET_REMINDER"
            putExtra("note_id", note.id)
            putExtra("reminder_time", reminderTime.toEpochMilliseconds())
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            note.id.toInt(),
            setReminderIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // 格式化时间显示
        val formattedTime = formatDateTime(reminderTime)

        // 构建通知
        val notification = NotificationCompat.Builder(this, REMINDER_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info) // 使用系统图标暂时代替
            .setContentTitle("Set reminder?")
            .setContentText("Found time reference: $formattedTime")
            .setStyle(NotificationCompat.BigTextStyle()
                .bigText("\"${note.content}\"\n\nWould you like to set a reminder for $formattedTime?"))
            .addAction(
                android.R.drawable.ic_lock_idle_alarm,
                "Set Reminder",
                pendingIntent
            )
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        notificationManager.notify(note.id.toInt(), notification)
    }

    private fun formatDateTime(instant: Instant): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // API 26+ 使用 java.time
                val localDateTime = instant.toJavaInstant()
                    .atZone(ZoneId.systemDefault())
                    .toLocalDateTime()

                val formatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
                localDateTime.format(formatter)
            } else {
                // API 24-25 使用 SimpleDateFormat
                val date = java.util.Date(instant.toEpochMilliseconds())
                val dateFormat = java.text.DateFormat.getDateTimeInstance(
                    java.text.DateFormat.SHORT,
                    java.text.DateFormat.SHORT,
                    java.util.Locale.getDefault()
                )
                dateFormat.format(date)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to format date time", e)
            // 返回 ISO-8601 格式作为后备
            instant.toString()
        }
    }

    /**
     * 监听实时的输入事件（可选功能）
     * 可以实时捕获用户输入，而不仅仅在截图时
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        when (event?.eventType) {
            // 文本变化事件
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                val source = event.source
                if (source != null && isInputField(source)) {
                    val text = event.text?.firstOrNull()?.toString()
                        ?: source.text?.toString()

                    if (!text.isNullOrBlank()) {
                        Log.v(TAG, "Text changed: $text")
                        // 可以选择在这里实时保存，或者等待截图触发
                    }
                    source.recycle()
                }
            }

            // 焦点变化事件
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                val source = event.source
                if (source != null && isInputField(source)) {
                    Log.v(TAG, "Input field focused: ${source.className}")
                    source.recycle()
                }
            }
        }
    }

    override fun onInterrupt() {
        Log.d(TAG, "Service interrupted")
    }

    override fun onDestroy() {
        super.onDestroy()

        // 1. 先取消所有协程任务
        serviceScope.cancel("Service is being destroyed")

        // 2. 注销内容观察者
        contentObserver?.let {
            try {
                contentResolver.unregisterContentObserver(it)
            } catch (e: Exception) {
                Log.e(TAG, "Error unregistering content observer", e)
            }
            contentObserver = null
        }

        // 3. 清理缓存
        capturedTextCache.clear()

        // 4. 确保所有协程已结束
        runBlocking {
            serviceScope.coroutineContext[Job]?.children?.forEach { it.join() }
        }

        Log.d(TAG, "Service destroyed and all resources cleaned up")
    }

    /**
     * 数据收集容器
     */
    private data class CapturedData(
        val inputTexts: MutableList<String> = mutableListOf(),
        val labels: MutableList<String> = mutableListOf(),
        var context: String = ""
    )
}