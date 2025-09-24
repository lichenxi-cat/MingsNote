package com.catli.mingsnote.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 应用图标管理系统
 *
 * 集中管理所有应用图标，提供：
 * - 统一的图标访问点
 * - RTL语言支持（AutoMirrored图标）
 * - 类型安全的图标引用
 * - 未来图标变更的单点管理
 */
object AppIcons {
    // 导航相关
    val ArrowBack: ImageVector = Icons.AutoMirrored.Filled.ArrowBack
    val Help: ImageVector = Icons.AutoMirrored.Filled.HelpOutline

    // 应用特定
    val StickyNote: ImageVector = Icons.AutoMirrored.Filled.StickyNote2

    // 通用操作
    val Add: ImageVector = Icons.Default.Add
    val Delete: ImageVector = Icons.Default.Delete
    val Edit: ImageVector = Icons.Default.Edit
    val Search: ImageVector = Icons.Default.Search
    val Clear: ImageVector = Icons.Default.Clear
    val Settings: ImageVector = Icons.Default.Settings
    val Close: ImageVector = Icons.Default.Close

    // 媒体相关
    val AddPhoto: ImageVector = Icons.Default.AddPhotoAlternate
    val PhotoCamera: ImageVector = Icons.Default.PhotoCamera
    val BrokenImage: ImageVector = Icons.Default.BrokenImage

    // 通知和时间
    val Notifications: ImageVector = Icons.Default.Notifications
    val AccessTime: ImageVector = Icons.Default.AccessTime

    // 状态指示
    val Check: ImageVector = Icons.Default.Check
    val CheckCircle: ImageVector = Icons.Default.CheckCircle
    val Warning: ImageVector = Icons.Default.Warning
    val Info: ImageVector = Icons.Default.Info
    val BatteryAlert: ImageVector = Icons.Default.BatteryAlert

    // 内容相关
    val ContentPaste: ImageVector = Icons.Default.ContentPaste
    val TextFields: ImageVector = Icons.Default.TextFields
    val Language: ImageVector = Icons.Default.Language
    val QuestionMark: ImageVector = Icons.Default.QuestionMark

    // 展开/收起
    val ExpandMore: ImageVector = Icons.Default.ExpandMore
    val ExpandLess: ImageVector = Icons.Default.ExpandLess
}