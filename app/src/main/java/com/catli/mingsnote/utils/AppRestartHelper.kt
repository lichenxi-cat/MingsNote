package com.catli.mingsnote.utils

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.ComponentActivity
import com.catli.mingsnote.MainActivity
import kotlin.system.exitProcess

/**
 * 应用重启助手
 * 用于在语言切换等场景下优雅地重启应用
 */
object AppRestartHelper {

    /**
     * 重启应用
     * 使用 AlarmManager 在短暂延迟后重新启动应用，确保状态完全刷新
     */
    fun restartApp(context: Context, delayMillis: Long = 100L) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
        )

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.set(
            AlarmManager.RTC,
            System.currentTimeMillis() + delayMillis,
            pendingIntent
        )

        // 结束当前进程
        exitProcess(0)
    }

    /**
     * 软重启 - 仅重启 Activity 栈
     * 适用于不需要完全重启应用的场景
     */
    fun softRestart(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        context.startActivity(intent)

        // 如果是任何 Activity 上下文，结束当前 Activity
        if (context is androidx.activity.ComponentActivity) {
            context.finish()
        }
    }
}