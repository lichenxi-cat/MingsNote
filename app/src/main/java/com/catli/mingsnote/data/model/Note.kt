package com.catli.mingsnote.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

@Entity(tableName = "notes")
data class Note(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val content: String,
    val extractedText: String? = null,  // 从截图中提取的文字
    val hasReminder: Boolean = false,
    val reminderTime: Instant? = null,
    val createdAt: Instant = Clock.System.now(),
    val updatedAt: Instant = Clock.System.now(),
    val screenshotPath: String? = null  // 截图保存路径
)