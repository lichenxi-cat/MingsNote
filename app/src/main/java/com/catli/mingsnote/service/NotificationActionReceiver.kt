package com.catli.mingsnote.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.catli.mingsnote.BuildConfig
import com.catli.mingsnote.utils.LocaleHelper
import com.catli.mingsnote.constants.PreferencesConstants
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class NotificationActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var contentCaptureHandler: ContentCaptureHandler

    override fun onReceive(context: Context, intent: Intent) {
        // 应用语言设置到 context
        val prefs = context.getSharedPreferences(PreferencesConstants.PREFS_NAME, Context.MODE_PRIVATE)
        val languageCode = prefs.getString(PreferencesConstants.KEY_LANGUAGE_CODE, PreferencesConstants.DEFAULT_LANGUAGE)
            ?: PreferencesConstants.DEFAULT_LANGUAGE
        val localizedContext = LocaleHelper.wrap(context, languageCode)

        when (intent.action) {
            "ACTION_SAVE_NOTE" -> {
                val content = intent.getStringExtra("trigger_content") ?: return
                val source = intent.getStringExtra("trigger_source") ?: return
                val hasImage = intent.getBooleanExtra("trigger_has_image", false)
                val packageName = intent.getStringExtra("trigger_package")
                val notificationId = intent.getIntExtra("notification_id", -1)

                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "User confirmed saving note from $source")
                }

                val triggerInfo = TriggerInfo(
                    content = content,
                    hasImage = hasImage,
                    source = source,
                    needsConfirmation = false, // 已经确认
                    packageName = packageName
                )

                contentCaptureHandler.saveNote(triggerInfo)

                // 取消确认通知
                if (notificationId != -1) {
                    val notificationManager = localizedContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    notificationManager.cancel(notificationId)
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Dismissed confirmation notification with ID: $notificationId")
                    }
                }
            }

            "ACTION_DISMISS" -> {
                val notificationId = intent.getIntExtra("notification_id", -1)
                if (notificationId != -1) {
                    val notificationManager = localizedContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    notificationManager.cancel(notificationId)
                }
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "User dismissed confirmation notification")
                }
            }

            "ACTION_SET_REMINDER" -> {
                val noteId = intent.getLongExtra("note_id", -1L)
                val whenMs = intent.getLongExtra("reminder_at", -1L)
                val title = intent.getStringExtra("title")
                val preview = intent.getStringExtra("content_preview") ?: ""
                val notificationId = intent.getIntExtra("notification_id", -1)
                if (noteId != -1L && whenMs > 0) {
                    contentCaptureHandler.setReminderOnNote(
                        noteId = noteId,
                        reminderAt = kotlinx.datetime.Instant.fromEpochMilliseconds(whenMs),
                        title = title,
                        contentPreview = preview
                    )
                }
                if (notificationId != -1) {
                    val nm = localizedContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.cancel(notificationId)
                }
                if (BuildConfig.DEBUG) Log.d(TAG, "User accepted reminder for note=$noteId")
            }

            "ACTION_REMINDER_DECISION_DISMISS" -> {
                val notificationId = intent.getIntExtra("notification_id", -1)
                if (notificationId != -1) {
                    val nm = localizedContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.cancel(notificationId)
                }
                if (BuildConfig.DEBUG) Log.d(TAG, "User declined reminder after clipboard save")
            }
        }
    }

    companion object {
        private const val TAG = "NotificationActionReceiver"
    }
}