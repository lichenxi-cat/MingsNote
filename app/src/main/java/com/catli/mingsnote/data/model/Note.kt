package com.catli.mingsnote.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

@Entity(tableName = "notes")
data class Note(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String? = null,
    val content: String, // 现在支持富文本格式，包含图片引用
    val extractedText: String? = null,  // 从截图中提取的文字
    val hasReminder: Boolean = false,
    val reminderTime: Instant? = null,
    val createdAt: Instant = Clock.System.now(),
    val updatedAt: Instant = Clock.System.now(),
    val screenshotPath: String? = null,  // 截图保存路径
    val attachments: String? = null, // JSON数组，存储附件信息（图片、文件等）
    val source: String? = null, // 来源："clipboard", "screenshot", "manual"
    val sourceTimestamp: Instant? = null // 剪贴板时间戳，用于去重
)