package com.catli.mingsnote.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlin.math.abs
import kotlinx.datetime.Instant

object ReminderScheduler {

    private const val ACTION_REMINDER = "com.catli.mingsnote.ACTION_REMINDER"

    fun schedule(
        context: Context,
        noteId: Long,
        triggerAt: Instant,
        title: String?,
        contentPreview: String
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_REMINDER
            putExtra("note_id", noteId)
            putExtra("title", title)
            putExtra("content_preview", contentPreview)
            putExtra("trigger_at", triggerAt.toEpochMilliseconds())
        }

        val requestCode = abs((noteId xor triggerAt.epochSeconds).toInt())
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val whenMillis = triggerAt.toEpochMilliseconds().coerceAtLeast(System.currentTimeMillis() + 1000L)

        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMillis, pendingIntent)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT -> {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, whenMillis, pendingIntent)
            }
            else -> {
                alarmManager.set(AlarmManager.RTC_WAKEUP, whenMillis, pendingIntent)
            }
        }
    }

    fun cancel(context: Context, noteId: Long, triggerAt: Instant) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_REMINDER
        }
        val requestCode = abs((noteId xor triggerAt.epochSeconds).toInt())
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
    }
}


