package com.catli.mingsnote.ui.screen

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import androidx.hilt.navigation.compose.hiltViewModel
import com.catli.mingsnote.ui.theme.AppDimensions
import com.catli.mingsnote.ui.theme.AppIcons
import com.catli.mingsnote.ui.viewmodel.NoteDetailViewModel
import com.catli.mingsnote.ui.component.AppScaffold
import com.catli.mingsnote.ui.component.AppTopBar
import com.catli.mingsnote.ui.component.RichEditor
import com.catli.mingsnote.ui.component.SpanRichEditText
import android.util.Log
import com.catli.mingsnote.BuildConfig
import com.catli.mingsnote.R
import kotlinx.datetime.toJavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent

private object NoteDetailConstants {
    // 日志标签
    const val TAG = "NoteDetail"

    // 时间相关常量
    const val AUTO_SAVE_DELAY_MS = 500L

    // 透明度相关常量
    const val TITLE_PLACEHOLDER_ALPHA = 0.5f
    const val BACKGROUND_GRADIENT_ALPHA = 0.3f
    const val REMINDER_TEXT_ALPHA = 0.8f
    const val SCREENSHOT_CARD_ALPHA = 0.8f
    const val PLACEHOLDER_TEXT_ALPHA = 0.7f
    const val DELETE_BUTTON_ALPHA = 0.5f

    // 文本长度限制
    const val AUTO_TITLE_MAX_LENGTH = 30

    // UI 尺寸常量
    const val STICKY_NOTE_MIN_HEIGHT_DP = 400
    const val IMAGE_DISPLAY_HEIGHT_DP = 200
    const val ERROR_ICON_SIZE_DP = 48

    // 阴影效果常量
    const val SHADOW_BASE_ALPHA = 0.05f
    const val SHADOW_ALPHA_DECREMENT = 0.01f
}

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
    var title by remember { mutableStateOf("") }
    var showDeleteDialog by remember { mutableStateOf(false) }

    // 初始化内容
    LaunchedEffect(note) {
        note?.let {
            if (content.isEmpty()) content = it.content
            if (title.isEmpty()) title = it.title ?: ""
        }
    }

    // 实时保存逻辑 - 内容变化去抖保存
    LaunchedEffect(title, content) {
        kotlinx.coroutines.delay(NoteDetailConstants.AUTO_SAVE_DELAY_MS)
        if (title != (note?.title ?: "") || content != (note?.content ?: "")) {
            viewModel.saveNote(title.ifBlank { null }, content)
        }
    }

    val editorRef = remember { arrayOf<SpanRichEditText?>(null) }
    var pendingInsertUri by remember { mutableStateOf<Uri?>(null) }
    val context = LocalContext.current
    // 统一处理系统返回键：退出前进行时间检测
    androidx.activity.compose.BackHandler(enabled = true) {
        viewModel.detectTimeOnExit(content)
        if (viewModel.detectedTimes.value.isEmpty()) {
            onNavigateBack()
        }
    }
    // 统一的图片选择结果处理
    val onImagePicked: (Uri?) -> Unit = { uri ->
        if (BuildConfig.DEBUG) Log.d(NoteDetailConstants.TAG, "Image picker result: $uri")
        uri?.let {
            try {
                // 对于 OpenDocument 返回的 URI，尝试持久化；Photo Picker 返回的不需要
                context.contentResolver.takePersistableUriPermission(
                    it, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: SecurityException) {
                android.util.Log.w(NoteDetailConstants.TAG, "No permission to persist URI permission", e)
            } catch (e: UnsupportedOperationException) {
                // Photo Picker返回的URI不支持持久化权限，这是正常的
                android.util.Log.d(NoteDetailConstants.TAG, "URI does not support persistent permissions (likely from Photo Picker)")
            } catch (e: Exception) {
                android.util.Log.w(NoteDetailConstants.TAG, "Failed to take persistable URI permission", e)
            }
            val editor = editorRef[0]
            if (editor != null) {
                // 确保编辑器获得焦点，但保持用户当前的光标位置
                try {
                    editor.requestFocus()
                } catch (e: Exception) {
                    android.util.Log.w(NoteDetailConstants.TAG, "Failed to set editor focus", e)
                }
                editor.insertImageFromUri(it) {
                    // 使用回调确保图片插入完成后再保存
                    try {
                        val latest = editor.toContentString()
                        android.util.Log.d(NoteDetailConstants.TAG, "=== NOTE SAVE DEBUG ===")
                        android.util.Log.d(NoteDetailConstants.TAG, "Save callback triggered after image insertion")
                        android.util.Log.d(NoteDetailConstants.TAG, "Content to save length: ${latest.length}")
                        android.util.Log.d(NoteDetailConstants.TAG, "Content preview: '${latest.take(200)}...'")
                        android.util.Log.d(NoteDetailConstants.TAG, "Has image markers: ${latest.contains("[[IMAGE:")}")
                        android.util.Log.d(NoteDetailConstants.TAG, "Title: '${title.ifBlank { null }}'")

                        viewModel.saveNote(title.ifBlank { null }, latest)

                        android.util.Log.d(NoteDetailConstants.TAG, "saveNote() called with content")
                        android.util.Log.d(NoteDetailConstants.TAG, "=== NOTE SAVE DEBUG END ===")
                    } catch (e: Exception) {
                        android.util.Log.e(NoteDetailConstants.TAG, "Failed to save note after image insertion", e)
                    }
                }
            } else {
                pendingInsertUri = it
            }
        }
    }

    // Android 13+ 使用系统 Photo Picker
    val pickVisualMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = onImagePicked
    )

    // 低版本回退到 Storage Access Framework 的 OpenDocument
    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = onImagePicked
    )

    AppScaffold(
        topBar = {
            AppTopBar(
                title = {
                    Column {
                        androidx.compose.foundation.text.BasicTextField(
                            value = title,
                            onValueChange = { title = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            ),
                            decorationBox = { inner ->
                                if (title.isBlank()) {
                                    Text(
                                        text = stringResource(R.string.note_detail_untitled),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = NoteDetailConstants.TITLE_PLACEHOLDER_ALPHA)
                                    )
                                }
                                inner()
                            }
                        )
                        val updatedAt = note?.updatedAt
                        if (updatedAt != null) {
                            Text(
                                text = formatDateTime(updatedAt),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.detectTimeOnExit(content)
                        // 若无检测结果则直接返回；有检测结果则弹窗，用户确认后再返回
                        if (viewModel.detectedTimes.value.isEmpty()) {
                            onNavigateBack()
                        }
                    }) {
                        Icon(AppIcons.ArrowBack, contentDescription = stringResource(R.string.note_detail_back))
                    }
                },
                actions = {
                    // 新建和已有笔记都可以添加图片
                    IconButton(onClick = {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            pickVisualMediaLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        } else {
                            openDocumentLauncher.launch(arrayOf("image/*"))
                        }
                    }) {
                        Icon(
                            AppIcons.AddPhoto,
                            contentDescription = stringResource(R.string.note_detail_add_image)
                        )
                    }
                    // 删除：已有笔记确认删除，新笔记放弃返回
                    IconButton(onClick = {
                        if (note == null) {
                            onNavigateBack()
                        } else {
                            showDeleteDialog = true
                        }
                    }) {
                        Icon(
                            AppIcons.Delete,
                            contentDescription = stringResource(R.string.note_detail_delete),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                // 顶部由 AppTopBar 处理；底部的 IME 由编辑区域自身处理，避免整屏空白
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = NoteDetailConstants.BACKGROUND_GRADIENT_ALPHA)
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
                        android.util.Log.d(NoteDetailConstants.TAG, "Content changed via StickyNoteCard: length=${it.length}, has images=${it.contains("[[IMAGE:")}")
                        content = it
                    },
                    onEditorReady = { editor ->
                        editorRef[0] = editor
                        pendingInsertUri?.let { uri ->
                            editor.insertImageFromUri(uri)
                            pendingInsertUri = null
                        }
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
                                AppIcons.Notifications,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.note_detail_reminder_set),
                                    fontWeight = FontWeight.Medium
                                )
                                note?.reminderTime?.let {
                                    Text(
                                        formatDateTime(it),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = NoteDetailConstants.REMINDER_TEXT_ALPHA)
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
                            containerColor = androidx.compose.ui.graphics.Color(0xFFF3E5F5).copy(alpha = NoteDetailConstants.SCREENSHOT_CARD_ALPHA)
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
                                AppIcons.PhotoCamera,
                                contentDescription = null,
                                tint = androidx.compose.ui.graphics.Color(0xFF8E24AA),
                                modifier = Modifier.size(AppDimensions.current.iconSizeSmall)
                            )
                            Text(
                                stringResource(R.string.note_detail_captured_from_screenshot),
                                style = MaterialTheme.typography.bodySmall,
                                color = androidx.compose.ui.graphics.Color(0xFF4A148C),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // 加载指示器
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
            title = { Text(stringResource(R.string.note_detail_error_title)) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { viewModel.clearError() }) {
                    Text(stringResource(R.string.note_detail_error_ok))
                }
            }
        )
    }

    // 删除确认对话框
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.note_detail_delete_note_title)) },
            text = { Text(stringResource(R.string.note_detail_delete_note_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteNote()
                        onNavigateBack()
                    }
                ) {
                    Text(stringResource(R.string.note_detail_delete_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.note_detail_cancel))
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
                        AppIcons.AccessTime,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(stringResource(R.string.note_detail_time_detected_title))
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.note_detail_time_detected_message))
                    detectedTimes.take(1).forEach { parsedTime ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            )
                        ) {
                            Text(
                                text = formatDateTime(parsedTime.instant),
                                modifier = Modifier.padding(8.dp),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.note_detail_reminder_will_be_set),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.confirmAndSetReminder(title.ifBlank { null }, content)
                    onNavigateBack()
                }) {
                    Text(stringResource(R.string.note_detail_set_reminder))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.dismissReminderDialog()
                    onNavigateBack()
                }) {
                    Text(stringResource(R.string.note_detail_skip_reminder))
                }
            }
        )
    }
}

private fun formatDateTime(instant: kotlinx.datetime.Instant): String {
    val localDateTime = instant.toJavaInstant()
        .atZone(ZoneId.systemDefault())
        .toLocalDateTime()

    return DateTimeFormatter
        .ofLocalizedDateTime(FormatStyle.MEDIUM)
        .withLocale(Locale.getDefault())
        .format(localDateTime)
}

private fun deriveTitle(content: String): String {
    // 取首行非空文字，去掉图片标记
    val noImages = content.replace(Regex("\\[\\[IMAGE:[^\\]]+\\]\\]"), "").trim()
    val firstLine = noImages.lineSequence().firstOrNull { it.isNotBlank() } ?: ""
    return firstLine.take(NoteDetailConstants.AUTO_TITLE_MAX_LENGTH)
}

/**
 * 拟物化便签纸组件
 */
@Composable
private fun StickyNoteCard(
    content: String,
    onContentChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onEditorReady: (SpanRichEditText) -> Unit = {}
) {
    Box(
        modifier = modifier
    ) {
        // 阴影层（多层阴影营造深度感）
        repeat(3) { index ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = NoteDetailConstants.STICKY_NOTE_MIN_HEIGHT_DP.dp)
                    .offset(
                        x = (index * 2).dp,
                        y = (index * 3).dp
                    )
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        androidx.compose.ui.graphics.Color.Black.copy(alpha = NoteDetailConstants.SHADOW_BASE_ALPHA - index * NoteDetailConstants.SHADOW_ALPHA_DECREMENT)
                    )
            )
        }

        // 主要便签纸
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = NoteDetailConstants.STICKY_NOTE_MIN_HEIGHT_DP.dp)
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


                // 富文本显示/编辑区域（使用稳定的 RichEditText 封装）
                RichEditor(
                    content = content,
                    onContentChange = onContentChange,
                    onEditorReady = onEditorReady,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = AppDimensions.current.spaceMedium,
                            end = AppDimensions.current.spaceMedium,
                            top = AppDimensions.current.spaceSmall,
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
                        text = stringResource(R.string.note_detail_placeholder),
                        color = androidx.compose.ui.graphics.Color(0xFF8D6E63).copy(alpha = NoteDetailConstants.PLACEHOLDER_TEXT_ALPHA),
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
            RichEditor(
                content = content,
                onContentChange = onContentChange,
                modifier = Modifier.fillMaxSize()
            )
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
                    contentDescription = stringResource(R.string.note_detail_note_image),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(NoteDetailConstants.IMAGE_DISPLAY_HEIGHT_DP.dp),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(NoteDetailConstants.IMAGE_DISPLAY_HEIGHT_DP.dp)
                        .background(MaterialTheme.colorScheme.errorContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            AppIcons.BrokenImage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(NoteDetailConstants.ERROR_ICON_SIZE_DP.dp)
                        )
                        Text(
                            stringResource(R.string.note_detail_image_lost),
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
                        androidx.compose.ui.graphics.Color.Black.copy(alpha = NoteDetailConstants.DELETE_BUTTON_ALPHA),
                        CircleShape
                    )
                    .size(32.dp)
            ) {
                Icon(
                    AppIcons.Close,
                    contentDescription = stringResource(R.string.note_detail_delete_image),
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
            title = { Text(stringResource(R.string.note_detail_delete_image_title)) },
            text = { Text(stringResource(R.string.note_detail_delete_image_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteImage()
                        showDeleteDialog = false
                    }
                ) {
                    Text(stringResource(R.string.note_detail_delete_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.note_detail_cancel))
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
