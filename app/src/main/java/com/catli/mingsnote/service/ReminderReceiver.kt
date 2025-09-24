package com.catli.mingsnote.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.catli.mingsnote.R

class ReminderReceiver : BroadcastReceiver() {

    companion object {
        private const val ACTION_REMINDER = "com.catli.mingsnote.ACTION_REMINDER"
        private const val ACTION_REMINDER_CLICK = "com.catli.mingsnote.ACTION_REMINDER_CLICK"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (action == ACTION_REMINDER_CLICK) {
            // 用户点击通知，仅自动清除（autoCancel 配合一个 no-op 广播）
            val noteId = intent.getLongExtra("note_id", -1L)
            if (noteId != -1L) {
                notificationManager.cancel(noteId.toInt())
            }
            return
        }

        // 默认：到点触发，展示提醒通知
        val noteId = intent.getLongExtra("note_id", -1L)
        val title = intent.getStringExtra("title")
        val preview = intent.getStringExtra("content_preview") ?: ""

        val channelId = "reminders"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Reminders",
                NotificationManager.IMPORTANCE_HIGH
            )
            notificationManager.createNotificationChannel(channel)
        }

        // 点击仅清除通知：使用 no-op 广播 PendingIntent
        val clickIntent = Intent(context, ReminderReceiver::class.java).apply {
            setAction(ACTION_REMINDER_CLICK)
            putExtra("note_id", noteId)
        }
        val clickPendingIntent = PendingIntent.getBroadcast(
            context,
            noteId.toInt(),
            clickIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title ?: context.getString(R.string.note_detail_reminder_set))
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(clickPendingIntent)
            .build()

        notificationManager.notify(noteId.toInt(), notif)
    }
}


