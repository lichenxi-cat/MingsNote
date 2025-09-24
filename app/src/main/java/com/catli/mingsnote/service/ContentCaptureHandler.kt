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
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.catli.mingsnote.BuildConfig
import com.catli.mingsnote.MainActivity
import com.catli.mingsnote.R
import com.catli.mingsnote.data.model.Note
import com.catli.mingsnote.data.repository.NoteRepository
import com.catli.mingsnote.data.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 内容捕获触发信息
 */
data class TriggerInfo(
    val content: String,
    val hasImage: Boolean = false,
    val source: String, // 来源："screenshot", "clipboard"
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
    private val settingsRepository: SettingsRepository,
    private val timeParserService: TimeParserService,
    private val richContentManager: RichContentManager
) {
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        createNotificationChannels()
    }

    /**
     * 处理捕获到的内容
     */
    fun handleCapturedContent(triggerInfo: TriggerInfo) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Handling captured content from ${triggerInfo.source}: ${triggerInfo.content}")
            Log.d(TAG, "Needs confirmation: ${triggerInfo.needsConfirmation}")
        }

        if (triggerInfo.needsConfirmation) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Showing confirmation notification")
            }
            showConfirmationNotification(triggerInfo)
        } else {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Saving note directly")
            }
            saveNote(triggerInfo)
        }
    }

    /**
     * 保存笔记
     */
    fun saveNote(triggerInfo: TriggerInfo) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "=== Starting saveNote process ===")
            Log.d(TAG, "Content: ${triggerInfo.content}")
            Log.d(TAG, "Source: ${triggerInfo.source}")
        }

        ProcessLifecycleOwner.get().lifecycleScope.launch {
            try {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Creating note object...")
                }
                val extractedText = if (triggerInfo.source == "screenshot") triggerInfo.content else null

                val note = Note(
                    content = triggerInfo.content,
                    createdAt = Clock.System.now(),
                    updatedAt = Clock.System.now(),
                    extractedText = extractedText,
                    hasReminder = false,
                    reminderTime = null
                )

                if (triggerInfo.source == "screenshot") {
                    // 截图触发：不检测时间，直接保存
                    noteRepository.insertNote(note)
                } else {
                    // 其他来源（如剪贴板）：直接保存，不检测时间
                    noteRepository.insertNote(note)
                }

                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Note saved successfully from ${triggerInfo.source}")
                }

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
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "=== Processing rich clipboard content ===")
        }

        ProcessLifecycleOwner.get().lifecycleScope.launch {
            try {
                // 检查是否已经处理过这个剪贴板内容
                if (clipboardTimestamp != null) {
                    val latestTimestamp = noteRepository.getLatestClipboardTimestamp()
                    val currentTimestamp = kotlinx.datetime.Instant.fromEpochMilliseconds(clipboardTimestamp)

                    if (latestTimestamp != null && currentTimestamp <= latestTimestamp) {
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "⏭️ Clipboard content already processed (timestamp: $currentTimestamp <= $latestTimestamp)")
                        }
                        return@launch
                    }
                }

                // 处理剪贴板内容，提取文字和图片
                val (content, attachments) = richContentManager.processClipboardContent(clipData)

                if (content.isNotEmpty() || attachments.isNotEmpty()) {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Rich content processed: text=${content.take(PREVIEW_TEXT_LENGTH)}..., images=${attachments.size}")
                    }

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

                    // 剪贴板触发：直接保存，不检测时间
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Inserting rich note to repository...")
                    }
                    noteRepository.insertNote(note)
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Rich note saved successfully from clipboard")
                    }

                } else {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "No suitable content found in clipboard")
                    }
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
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "=== Creating confirmation notification ===")
            Log.d(TAG, "Checking notification permission...")
        }

        // 检查通知权限
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Log.e(TAG, "[ERROR] POST_NOTIFICATIONS permission not granted!")
                return
            } else {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "[SUCCESS] POST_NOTIFICATIONS permission granted")
                }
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
            notificationId * 10 + 0,
            yesIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val noPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 1,
            noIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val preview = if (triggerInfo.content.length > PREVIEW_TEXT_LENGTH) {
            triggerInfo.content.take(PREVIEW_TEXT_LENGTH) + "..."
        } else {
            triggerInfo.content
        }

        val titleRes = when (triggerInfo.source) {
            "screenshot" -> R.string.save_screenshot_to_note
            "clipboard" -> R.string.save_clipboard_to_note
            else -> R.string.save_screenshot_to_note
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Building notification...")
        }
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

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Posting notification with ID: $notificationId")
        }
        notificationManager.notify(notificationId, notification)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "[SUCCESS] Notification posted successfully")
        }

        // 验证通知是否真的发送了
        val activeNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            notificationManager.activeNotifications?.size ?: 0
        } else {
            -1
        }
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Active notifications count: $activeNotifications")
        }
    }

    /**
     * 针对已保存的内容，提示用户是否设置提醒（用于剪贴板等场景的二次确认）
     */
    private fun showReminderDecisionNotification(
        noteId: Long,
        reminderAt: Instant,
        title: String?,
        contentPreview: String
    ) {
        val notificationId = (noteId xor reminderAt.epochSeconds).toInt()

        val yesIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = "ACTION_SET_REMINDER"
            putExtra("note_id", noteId)
            putExtra("reminder_at", reminderAt.toEpochMilliseconds())
            putExtra("title", title)
            putExtra("content_preview", contentPreview)
            putExtra("notification_id", notificationId)
        }
        val noIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = "ACTION_REMINDER_DECISION_DISMISS"
            putExtra("notification_id", notificationId)
        }

        val yesPending = PendingIntent.getBroadcast(
            context, 2000 + notificationId, yesIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val noPending = PendingIntent.getBroadcast(
            context, 3000 + notificationId, noIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CONFIRMATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.note_detail_time_detected_title))
            .setContentText(contentPreview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentPreview))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(R.drawable.ic_notification, context.getString(R.string.note_detail_set_reminder), yesPending)
            .addAction(R.drawable.ic_notification, context.getString(R.string.note_detail_skip_reminder), noPending)
            .build()

        notificationManager.notify(notificationId, notification)
    }

    /**
     * 为指定笔记设置提醒并调度
     */
    fun setReminderOnNote(noteId: Long, reminderAt: Instant, title: String?, contentPreview: String) {
        // 检查智能提醒功能是否启用
        if (!settingsRepository.settings.value.isSmartRemindersEnabled) {
            return
        }

        ProcessLifecycleOwner.get().lifecycleScope.launch {
            val existing = noteRepository.getNoteById(noteId)
            if (existing != null) {
                val updated = existing.copy(hasReminder = true, reminderTime = reminderAt, updatedAt = Clock.System.now())
                noteRepository.updateNote(updated)
                ReminderScheduler.schedule(context, noteId, reminderAt, title, contentPreview)
            }
        }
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

        // 文本预览相关常量
        private const val PREVIEW_TEXT_LENGTH = 50
    }
}