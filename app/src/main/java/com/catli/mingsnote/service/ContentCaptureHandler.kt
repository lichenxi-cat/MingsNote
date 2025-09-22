package com.catli.mingsnote.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.catli.mingsnote.MainActivity
import com.catli.mingsnote.R
import com.catli.mingsnote.data.model.Note
import com.catli.mingsnote.data.repository.NoteRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 内容捕获触发信息
 */
data class TriggerInfo(
    val content: String,
    val hasImage: Boolean = false,
    val source: String, // "screenshot" or "clipboard"
    val needsConfirmation: Boolean = false,
    val packageName: String? = null
)

/**
 * 统一处理截图和剪贴板触发的内容捕获
 */
@Singleton
class ContentCaptureHandler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val noteRepository: NoteRepository,
    private val timeParserService: TimeParserService,
    private val richContentManager: RichContentManager
) {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        createNotificationChannels()
    }

    /**
     * 处理捕获到的内容
     */
    fun handleCapturedContent(triggerInfo: TriggerInfo) {
        Log.d(TAG, "Handling captured content from ${triggerInfo.source}: ${triggerInfo.content}")
        Log.d(TAG, "Needs confirmation: ${triggerInfo.needsConfirmation}")

        if (triggerInfo.needsConfirmation) {
            Log.d(TAG, "Showing confirmation notification")
            showConfirmationNotification(triggerInfo)
        } else {
            Log.d(TAG, "Saving note directly")
            saveNote(triggerInfo)
        }
    }

    /**
     * 保存笔记
     */
    fun saveNote(triggerInfo: TriggerInfo) {
        Log.d(TAG, "=== Starting saveNote process ===")
        Log.d(TAG, "Content: ${triggerInfo.content}")
        Log.d(TAG, "Source: ${triggerInfo.source}")

        scope.launch {
            try {
                Log.d(TAG, "Creating note object...")
                val extractedText = if (triggerInfo.source == "screenshot") triggerInfo.content else null

                val note = Note(
                    content = triggerInfo.content,
                    createdAt = Clock.System.now(),
                    updatedAt = Clock.System.now(),
                    extractedText = extractedText,
                    hasReminder = false,
                    reminderTime = null
                )

                // 检测时间并设置提醒
                Log.d(TAG, "Parsing time references...")
                val detectedTimes = timeParserService.parseTimeReferences(triggerInfo.content)
                Log.d(TAG, "Found ${detectedTimes.size} time references")

                if (detectedTimes.isNotEmpty()) {
                    val reminderTime = detectedTimes.first().instant
                    Log.d(TAG, "Setting reminder for: $reminderTime")
                    val updatedNote = note.copy(
                        hasReminder = true,
                        reminderTime = reminderTime
                    )
                    Log.d(TAG, "Inserting note with reminder to repository...")
                    noteRepository.insertNote(updatedNote)
                    Log.d(TAG, "Note with reminder inserted successfully")
                } else {
                    Log.d(TAG, "Inserting note without reminder to repository...")
                    noteRepository.insertNote(note)
                    Log.d(TAG, "Note inserted successfully")
                }

                Log.d(TAG, "Note saved successfully from ${triggerInfo.source}")

            } catch (e: Exception) {
                Log.e(TAG, "Failed to save note from ${triggerInfo.source}", e)
                showErrorNotification("Failed to save note: ${e.message}")
            }
        }
    }

    /**
     * 处理剪贴板富内容（支持文字和图片混排）
     */
    fun handleClipboardRichContent(clipData: ClipData, clipboardTimestamp: Long? = null, needsConfirmation: Boolean = false) {
        Log.d(TAG, "=== Processing rich clipboard content ===")

        scope.launch {
            try {
                // 检查是否已经处理过这个剪贴板内容
                if (clipboardTimestamp != null) {
                    val latestTimestamp = noteRepository.getLatestClipboardTimestamp()
                    val currentTimestamp = kotlinx.datetime.Instant.fromEpochMilliseconds(clipboardTimestamp)

                    if (latestTimestamp != null && currentTimestamp <= latestTimestamp) {
                        Log.d(TAG, "⏭️ Clipboard content already processed (timestamp: $currentTimestamp <= $latestTimestamp)")
                        return@launch
                    }
                }

                // 处理剪贴板内容，提取文字和图片
                val (content, attachments) = richContentManager.processClipboardContent(clipData)

                if (content.isNotEmpty() || attachments.isNotEmpty()) {
                    Log.d(TAG, "Rich content processed: text=${content.take(50)}..., images=${attachments.size}")

                    // 创建带附件信息的笔记
                    val extractedText = null // 剪贴板内容不需要提取文字
                    val attachmentsJson = richContentManager.attachmentsToJson(attachments)
                    val sourceTimestamp = clipboardTimestamp?.let {
                        kotlinx.datetime.Instant.fromEpochMilliseconds(it)
                    } ?: Clock.System.now()

                    val note = Note(
                        content = content,
                        createdAt = Clock.System.now(),
                        updatedAt = Clock.System.now(),
                        extractedText = extractedText,
                        hasReminder = false,
                        reminderTime = null,
                        attachments = attachmentsJson,
                        source = "clipboard",
                        sourceTimestamp = sourceTimestamp
                    )

                    // 检测时间并设置提醒
                    Log.d(TAG, "Parsing time references...")
                    val detectedTimes = timeParserService.parseTimeReferences(content)
                    Log.d(TAG, "Found ${detectedTimes.size} time references")

                    val finalNote = if (detectedTimes.isNotEmpty()) {
                        val reminderTime = detectedTimes.first().instant
                        Log.d(TAG, "Setting reminder for: $reminderTime")
                        note.copy(
                            hasReminder = true,
                            reminderTime = reminderTime
                        )
                    } else {
                        note
                    }

                    Log.d(TAG, "Inserting rich note to repository...")
                    noteRepository.insertNote(finalNote)
                    Log.d(TAG, "Rich note saved successfully from clipboard")

                } else {
                    Log.d(TAG, "No suitable content found in clipboard")
                }

            } catch (e: Exception) {
                Log.e(TAG, "Failed to process rich clipboard content", e)
                showErrorNotification("Failed to save clipboard content: ${e.message}")
            }
        }
    }

    /**
     * 显示确认通知
     */
    private fun showConfirmationNotification(triggerInfo: TriggerInfo) {
        Log.d(TAG, "=== Creating confirmation notification ===")
        Log.d(TAG, "Checking notification permission...")

        // 检查通知权限
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Log.e(TAG, "❌ POST_NOTIFICATIONS permission not granted!")
                return
            } else {
                Log.d(TAG, "✅ POST_NOTIFICATIONS permission granted")
            }
        }
        // 使用时间戳作为通知ID确保唯一性
        val notificationId = System.currentTimeMillis().toInt()

        val yesIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = "ACTION_SAVE_NOTE"
            putExtra("trigger_content", triggerInfo.content)
            putExtra("trigger_source", triggerInfo.source)
            putExtra("trigger_has_image", triggerInfo.hasImage)
            putExtra("trigger_package", triggerInfo.packageName)
            putExtra("notification_id", notificationId)
        }

        val noIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = "ACTION_DISMISS"
            putExtra("notification_id", notificationId)
        }

        val yesPendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            yesIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val noPendingIntent = PendingIntent.getBroadcast(
            context,
            1,
            noIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val preview = if (triggerInfo.content.length > 50) {
            triggerInfo.content.take(50) + "..."
        } else {
            triggerInfo.content
        }

        val titleRes = when (triggerInfo.source) {
            "screenshot" -> R.string.save_screenshot_to_note
            "clipboard" -> R.string.save_clipboard_to_note
            else -> R.string.save_screenshot_to_note
        }

        Log.d(TAG, "Building notification...")
        val notification = NotificationCompat.Builder(context, CONFIRMATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(titleRes))
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(triggerInfo.content))
            .setPriority(NotificationCompat.PRIORITY_MAX) // 最高优先级
            .setAutoCancel(true)
            .addAction(R.drawable.ic_notification, context.getString(R.string.notification_yes), yesPendingIntent)
            .addAction(R.drawable.ic_notification, context.getString(R.string.notification_no), noPendingIntent)
            .setDefaults(NotificationCompat.DEFAULT_ALL) // 添加声音、震动、灯光
            .setCategory(NotificationCompat.CATEGORY_MESSAGE) // 设置类别
            .setWhen(System.currentTimeMillis()) // 设置时间戳
            .setShowWhen(true) // 显示时间
            .setOngoing(false) // 不是持续通知
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC) // 公开可见
            .apply {
                // Android 12+ 的时间敏感性
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                }
            }
            .build()

        Log.d(TAG, "Posting notification with ID: $notificationId")
        notificationManager.notify(notificationId, notification)
        Log.d(TAG, "✅ Notification posted successfully")

        // 验证通知是否真的发送了
        val activeNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            notificationManager.activeNotifications?.size ?: 0
        } else {
            -1
        }
        Log.d(TAG, "Active notifications count: $activeNotifications")
    }


    /**
     * 显示错误通知
     */
    private fun showErrorNotification(message: String) {
        val notification = NotificationCompat.Builder(context, ERROR_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.mingsnote_error))
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }

    /**
     * 创建通知渠道
     */
    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channels = listOf(
                NotificationChannel(
                    CONFIRMATION_CHANNEL_ID,
                    "Capture Confirmation",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Notifications asking for confirmation to save captured content"
                    enableVibration(true)
                    enableLights(true)
                    setSound(null, null) // 使用默认声音
                    setShowBadge(true)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setAllowBubbles(true)
                    }
                },
                NotificationChannel(
                    ERROR_CHANNEL_ID,
                    "Errors",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Error notifications"
                }
            )

            channels.forEach { notificationManager.createNotificationChannel(it) }
        }
    }

    companion object {
        private const val TAG = "ContentCaptureHandler"
        private const val CONFIRMATION_CHANNEL_ID = "capture_confirmation"
        private const val ERROR_CHANNEL_ID = "errors"
    }
}