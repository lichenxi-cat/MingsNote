package com.catli.mingsnote.ui.screen

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import androidx.hilt.navigation.compose.hiltViewModel
import com.catli.mingsnote.ui.theme.AppDimensions
import com.catli.mingsnote.ui.viewmodel.NoteDetailViewModel
import android.util.Log
import kotlinx.datetime.toJavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteDetailScreen(
    noteId: Long,
    onNavigateBack: () -> Unit,
    viewModel: NoteDetailViewModel = hiltViewModel()
) {
    val note by viewModel.note.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val showReminderDialog by viewModel.showReminderDialog.collectAsState()
    val detectedTimes by viewModel.detectedTimes.collectAsState()

    var content by remember { mutableStateOf("") }
    var showDeleteDialog by remember { mutableStateOf(false) }

    // 初始化内容
    LaunchedEffect(note) {
        note?.let {
            if (content.isEmpty()) {
                content = it.content
            }
        }
    }

    // 实时保存逻辑 - 内容变化立即保存（包括清空）
    LaunchedEffect(content) {
        if (content != (note?.content ?: "")) {
            viewModel.saveNote(content)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (noteId == -1L) "New Note" else "Edit Note",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (note != null) {
                            Text(
                                text = formatDateTime(note!!.updatedAt),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (note != null) {
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        ),
                        radius = 1000f
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(AppDimensions.current.screenPadding),
                verticalArrangement = Arrangement.spacedBy(AppDimensions.current.spaceSmall)
            ) {
                // 拟物化便签纸效果
                StickyNoteCard(
                    content = content,
                    onContentChange = {
                        content = it
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = AppDimensions.current.spaceMedium)
                )

                // 显示提醒信息（如果有）
                AnimatedVisibility(
                    visible = note?.hasReminder == true,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.Default.Notifications,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Reminder Set",
                                    fontWeight = FontWeight.Medium
                                )
                                note?.reminderTime?.let {
                                    Text(
                                        formatDateTime(it),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
                    }
                }

                // 显示是否从截图提取
                if (note?.extractedText != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = androidx.compose.ui.graphics.Color(0xFFF3E5F5).copy(alpha = 0.8f)
                        ),
                        shape = RoundedCornerShape(AppDimensions.current.spaceSmall),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AppDimensions.current.spaceMedium),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppDimensions.current.spaceSmall)
                        ) {
                            Icon(
                                Icons.Default.PhotoCamera,
                                contentDescription = null,
                                tint = androidx.compose.ui.graphics.Color(0xFF8E24AA),
                                modifier = Modifier.size(AppDimensions.current.iconSizeSmall)
                            )
                            Text(
                                "✨ Captured from screenshot",
                                style = MaterialTheme.typography.bodySmall,
                                color = androidx.compose.ui.graphics.Color(0xFF4A148C),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Loading indicator
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    }

    // 错误提示
    errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { viewModel.clearError() },
            title = { Text("Error") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { viewModel.clearError() }) {
                    Text("OK")
                }
            }
        )
    }

    // 删除确认对话框
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Note") },
            text = { Text("Are you sure you want to delete this note? This action cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteNote()
                        onNavigateBack()
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // 时间检测提醒对话框
    if (showReminderDialog && detectedTimes.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissReminderDialog() },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.AccessTime,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text("Time Detected")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("We detected time references in your note:")
                    detectedTimes.forEach { parsedTime ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            )
                        ) {
                            Text(
                                text = "${parsedTime.description} - ${formatDateTime(parsedTime.instant)}",
                                modifier = Modifier.padding(8.dp),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Text(
                        "A reminder will be set for the detected time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissReminderDialog() }) {
                    Text("OK")
                }
            }
        )
    }
}

private fun formatDateTime(instant: kotlinx.datetime.Instant): String {
    val localDateTime = instant.toJavaInstant()
        .atZone(ZoneId.systemDefault())
        .toLocalDateTime()

    val formatter = DateTimeFormatter.ofPattern("MMM d, yyyy 'at' h:mm a")
    return localDateTime.format(formatter)
}

/**
 * 拟物化便签纸组件
 */
@Composable
private fun StickyNoteCard(
    content: String,
    onContentChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
    ) {
        // 阴影层（多层阴影营造深度感）
        repeat(3) { index ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 400.dp)
                    .offset(
                        x = (index * 2).dp,
                        y = (index * 3).dp
                    )
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.05f - index * 0.01f)
                    )
            )
        }

        // 主要便签纸
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 400.dp)
                .shadow(
                    elevation = 8.dp,
                    shape = RoundedCornerShape(16.dp),
                    clip = false
                ),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = androidx.compose.ui.graphics.Color(0xFFFFF9C4) // 便签纸黄色
            )
        ) {
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                // 便签纸纹理背景
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    androidx.compose.ui.graphics.Color(0xFFFFF9C4),
                                    androidx.compose.ui.graphics.Color(0xFFFFF59D).copy(alpha = 0.3f),
                                    androidx.compose.ui.graphics.Color(0xFFFFF9C4)
                                ),
                                startY = 0f,
                                endY = 100f
                            )
                        )
                )


                // 富文本显示/编辑区域
                RichContentEditor(
                    content = content,
                    onContentChange = onContentChange,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = AppDimensions.current.spaceMedium,
                            end = AppDimensions.current.spaceMedium,
                            top = AppDimensions.current.spaceMedium,
                            bottom = AppDimensions.current.spaceMedium
                        )
                )
            }
        }
    }
}

/**
 * 简洁的富文本编辑器 - 统一的编辑体验
 */
@Composable
private fun RichContentEditor(
    content: String,
    onContentChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // 解析内容，分离文字和图片用于显示
    val contentItems = parseRichContent(content)

    Column(modifier = modifier) {
        if (content.isBlank()) {
            // 空内容时显示纯文本编辑框
            OutlinedTextField(
                value = content,
                onValueChange = onContentChange,
                modifier = Modifier.fillMaxSize(),
                placeholder = {
                    Text(
                        text = "Write your note here...\n\n✨ Tip: Include time references like '明天下午3点' to set reminders automatically!",
                        color = androidx.compose.ui.graphics.Color(0xFF8D6E63).copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedTextColor = androidx.compose.ui.graphics.Color(0xFF3E2723),
                    unfocusedTextColor = androidx.compose.ui.graphics.Color(0xFF3E2723)
                ),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = androidx.compose.ui.graphics.Color(0xFF3E2723),
                    lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.2f
                )
            )
        } else {
            // 富文本编辑器：可视化编辑
            RichTextEditor(
                contentItems = contentItems,
                content = content,
                onContentChange = onContentChange,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * 真正的富文本编辑器 - 统一编辑区域，图文混排
 */
@Composable
private fun RichTextEditor(
    contentItems: List<ContentItem>,
    content: String,
    onContentChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // 统一的编辑器，显示所有内容
    Column(modifier = modifier) {
        // 主编辑区域 - 混合显示文字和图片
        if (contentItems.isEmpty()) {
            // 空内容时的编辑框
            OutlinedTextField(
                value = content,
                onValueChange = onContentChange,
                modifier = Modifier.fillMaxSize(),
                placeholder = {
                    Text(
                        text = "Write your note here...\n\n✨ Tip: Include time references like '明天下午3点' to set reminders automatically!",
                        color = androidx.compose.ui.graphics.Color(0xFF8D6E63).copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedTextColor = androidx.compose.ui.graphics.Color(0xFF3E2723),
                    unfocusedTextColor = androidx.compose.ui.graphics.Color(0xFF3E2723)
                ),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = androidx.compose.ui.graphics.Color(0xFF3E2723),
                    lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.2f
                )
            )
        } else {
            // 有内容时的混合显示和编辑
            MixedContentEditor(
                content = content,
                contentItems = contentItems,
                onContentChange = onContentChange,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * 混合内容编辑器 - 图文内联显示，图片夹在文本之间
 */
@Composable
private fun MixedContentEditor(
    content: String,
    contentItems: List<ContentItem>,
    onContentChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var editingText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        itemsIndexed(contentItems) { index, item ->
            when (item) {
                is ContentItem.Text -> {
                    if (editingIndex == index) {
                        // 正在编辑的文本块
                        OutlinedTextField(
                            value = editingText,
                            onValueChange = { newValue ->
                                editingText = newValue
                                // 实时更新内容
                                val newItems = contentItems.toMutableList()
                                newItems[index] = ContentItem.Text(newValue)
                                onContentChange(reconstructContent(newItems))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                                unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                                focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                                unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                                focusedTextColor = androidx.compose.ui.graphics.Color(0xFF3E2723),
                                unfocusedTextColor = androidx.compose.ui.graphics.Color(0xFF3E2723)
                            ),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = androidx.compose.ui.graphics.Color(0xFF3E2723),
                                lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.2f
                            ),
                            minLines = if (item.text.isBlank()) 2 else maxOf(2, item.text.count { it == '\n' } + 1)
                        )
                    } else {
                        // 静态显示的文本块
                        Text(
                            text = if (item.text.isNotBlank()) item.text else "点击编辑...",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = if (item.text.isNotBlank())
                                    androidx.compose.ui.graphics.Color(0xFF3E2723)
                                else androidx.compose.ui.graphics.Color(0xFF8D6E63).copy(alpha = 0.7f),
                                lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.2f
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    editingIndex = index
                                    editingText = item.text
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                                .defaultMinSize(minHeight = 40.dp)
                        )
                    }
                }
                is ContentItem.Image -> {
                    // 图片块 - 占据完整一行，但可以夹在文本之间
                    ImageDisplay(
                        imagePath = item.path,
                        onDeleteImage = {
                            val newContent = content.replace("[[IMAGE:${item.path}]]", "")
                                .replace(Regex("\n{3,}"), "\n\n")
                                .trim()
                            onContentChange(newContent)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    )
                }
            }
        }
    }

    // 点击其他地方时退出编辑模式
    LaunchedEffect(contentItems.size) {
        if (editingIndex != null && editingIndex!! >= contentItems.size) {
            editingIndex = null
        }
    }
}

/**
 * 图片显示组件 - 简洁的图片展示和删除功能
 */
@Composable
private fun ImageDisplay(
    imagePath: String,
    onDeleteImage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageFile = File(imagePath)
    var showDeleteDialog by remember { mutableStateOf(false) }

    Card(
        modifier = modifier,
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Box {
            if (imageFile.exists()) {
                Image(
                    painter = rememberAsyncImagePainter(
                        ImageRequest.Builder(context)
                            .data(imageFile)
                            .crossfade(true)
                            .build()
                    ),
                    contentDescription = "笔记图片",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .background(MaterialTheme.colorScheme.errorContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.BrokenImage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            "图片已丢失",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            // 删除按钮 - 右上角
            IconButton(
                onClick = { showDeleteDialog = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .background(
                        androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f),
                        CircleShape
                    )
                    .size(32.dp)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "删除图片",
                    tint = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }

    // 删除确认对话框
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("删除图片") },
            text = { Text("确定要删除这张图片吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteImage()
                        showDeleteDialog = false
                    }
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

/**
 * 重构内容：将ContentItem列表转换回字符串
 */
private fun reconstructContent(items: List<ContentItem>): String {
    return items.joinToString("\n") { item ->
        when (item) {
            is ContentItem.Text -> item.text
            is ContentItem.Image -> "[[IMAGE:${item.path}]]"
        }
    }
}

/**
 * 提取纯文字内容用于编辑（移除图片标记）
 */
private fun extractTextForEditing(content: String): String {
    val imagePattern = Regex("\\[\\[IMAGE:[^\\]]+\\]\\]")
    return content.replace(imagePattern, "")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
}

/**
 * 合并编辑后的文字和原有的图片
 */
private fun mergeTextWithImages(editedText: String, originalContent: String): String {
    // 提取原有的图片标记
    val imagePattern = Regex("\\[\\[IMAGE:[^\\]]+\\]\\]")
    val images = imagePattern.findAll(originalContent).map { it.value }.toList()

    // 如果有图片，就在末尾添加（简化处理）
    return if (images.isNotEmpty()) {
        val cleanText = editedText.trim()
        if (cleanText.isNotEmpty()) {
            "$cleanText\n\n${images.joinToString("\n\n")}"
        } else {
            images.joinToString("\n\n")
        }
    } else {
        editedText
    }
}

/**
 * 内容项类型：文字或图片
 */
sealed class ContentItem {
    data class Text(val text: String) : ContentItem()
    data class Image(val path: String) : ContentItem()
}

/**
 * 解析富文本内容，提取文字和图片
 */
private fun parseRichContent(content: String): List<ContentItem> {
    val items = mutableListOf<ContentItem>()
    val imagePattern = Regex("\\[\\[IMAGE:([^\\]]+)\\]\\]")

    var lastIndex = 0
    imagePattern.findAll(content).forEach { match ->
        // 添加图片前的文字
        if (match.range.first > lastIndex) {
            val text = content.substring(lastIndex, match.range.first).trim()
            if (text.isNotEmpty()) {
                items.add(ContentItem.Text(text))
            }
        }

        // 添加图片
        val imagePath = match.groupValues[1]
        items.add(ContentItem.Image(imagePath))

        lastIndex = match.range.last + 1
    }

    // 添加最后剩余的文字
    if (lastIndex < content.length) {
        val text = content.substring(lastIndex).trim()
        if (text.isNotEmpty()) {
            items.add(ContentItem.Text(text))
        }
    }

    return items
}

/**
 * 提取纯文本内容用于预览（移除图片标记）
 */
fun extractTextContent(content: String): String {
    val imagePattern = Regex("\\[\\[IMAGE:[^\\]]+\\]\\]")
    return content.replace(imagePattern, "[图片]").trim()
}

