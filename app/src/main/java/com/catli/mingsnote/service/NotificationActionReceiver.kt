package com.catli.mingsnote.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class NotificationActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var contentCaptureHandler: ContentCaptureHandler

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            "ACTION_SAVE_NOTE" -> {
                val content = intent.getStringExtra("trigger_content") ?: return
                val source = intent.getStringExtra("trigger_source") ?: return
                val hasImage = intent.getBooleanExtra("trigger_has_image", false)
                val packageName = intent.getStringExtra("trigger_package")
                val notificationId = intent.getIntExtra("notification_id", -1)

                Log.d(TAG, "User confirmed saving note from $source")

                val triggerInfo = TriggerInfo(
                    content = content,
                    hasImage = hasImage,
                    source = source,
                    needsConfirmation = false, // Already confirmed
                    packageName = packageName
                )

                contentCaptureHandler.saveNote(triggerInfo)

                // Dismiss the confirmation notification
                if (notificationId != -1) {
                    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    notificationManager.cancel(notificationId)
                    Log.d(TAG, "Dismissed confirmation notification with ID: $notificationId")
                }
            }

            "ACTION_DISMISS" -> {
                val notificationId = intent.getIntExtra("notification_id", -1)
                if (notificationId != -1) {
                    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    notificationManager.cancel(notificationId)
                }
                Log.d(TAG, "User dismissed confirmation notification")
            }
        }
    }

    companion object {
        private const val TAG = "NotificationActionReceiver"
    }
}