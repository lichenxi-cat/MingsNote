package com.catli.mingsnote

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.catli.mingsnote.base.BaseActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import androidx.navigation.NavType
import com.catli.mingsnote.service.ContentCaptureHandler
import com.catli.mingsnote.service.TriggerInfo
import com.catli.mingsnote.data.repository.NoteRepository
import com.catli.mingsnote.data.repository.SettingsRepository
import com.catli.mingsnote.data.model.Note
import android.util.Log
import com.catli.mingsnote.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.datetime.Instant
import javax.inject.Inject
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.catli.mingsnote.ui.screen.NoteDetailScreen
import com.catli.mingsnote.ui.screen.NoteListScreen
import com.catli.mingsnote.ui.screen.SettingsScreen
import com.catli.mingsnote.ui.theme.MingsNoteTheme
import com.catli.mingsnote.ui.theme.AppDimensions
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionStatus
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import dagger.hilt.android.AndroidEntryPoint

// 文件级常量 - 用于 Composable 函数
private const val MAIN_APP_TAG = "MainActivity.MainApp"
private const val CLIPBOARD_DIALOG_TAG = "MainActivity.ClipboardDialog"
private const val PERMISSION_DIALOG_TAG = "MainActivity.PermissionDialog"

@AndroidEntryPoint
class MainActivity : BaseActivity() {

    companion object {
        const val TAG = "MainActivity"
        const val WINDOW_FOCUS_DELAY_MS = 500L
    }

    @Inject
    lateinit var noteRepository: NoteRepository

    @Inject
    lateinit var contentCaptureHandler: ContentCaptureHandler

    @Inject
    lateinit var settingsRepository: SettingsRepository


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()


        setContent {
            MingsNoteTheme {
                MainApp(
                    onCheckClipboard = { checkClipboardContent() },
                    onSaveClipboard = { clipData, timestamp -> saveClipboardAsNote(clipData, timestamp) },
                    getLastProcessed = { settingsRepository.getLastClipboardTimestamp() to (settingsRepository.getLastClipboardSignature() ?: "") },
                    markProcessed = { ts, sig -> settingsRepository.markClipboardProcessed(ts, sig) },
                    isClipboardTriggerEnabled = { settingsRepository.settings.value.isClipboardTriggerEnabled }
                )
            }
        }
    }


    private fun checkClipboardContent(): Pair<ClipData, Long>? {
        return try {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "=== Checking clipboard content ===")
            }

            // 检查窗口是否有焦点，Android 10+ 剪贴板访问限制
            if (!hasWindowFocus()) {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "[ERROR] Window does not have focus, cannot access clipboard")
                }
                return null
            }

            val clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "ClipboardManager obtained: $clipboardManager")
            }

            val clipData = clipboardManager.primaryClip
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Primary clip: $clipData")
            }

            if (clipData != null) {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "ClipData is not null, itemCount: ${clipData.itemCount}")
                    Log.d(TAG, "ClipData description: ${clipData.description}")
                }

                if (clipData.itemCount > 0) {
                    // 获取剪贴板时间戳，API 26+ 肯定支持
                    val timestamp = clipData.description.timestamp
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Timestamp: $timestamp")
                    }

                    // 打印第一个项目的内容
                    val firstItem = clipData.getItemAt(0)
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "First item: text=${firstItem?.text}, uri=${firstItem?.uri}")
                    }

                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "[SUCCESS] Found clipboard with ${clipData.itemCount} items, timestamp: $timestamp")
                    }
                    return Pair(clipData, timestamp)
                } else {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "[ERROR] ClipData itemCount is 0")
                    }
                }
            } else {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "[ERROR] ClipData is null - this may be due to Android 10+ clipboard restrictions")
                }
            }

            if (BuildConfig.DEBUG) {
                Log.d(TAG, "[INFO] No clipboard content found")
            }
            null
        } catch (e: Exception) {
            Log.e(TAG, "[ERROR] Failed to check clipboard", e)
            null
        }
    }

    private fun saveClipboardAsNote(clipData: ClipData, timestamp: Long) {
        try {
            // 使用新的富内容处理方法，传递时间戳用于去重
            contentCaptureHandler.handleClipboardRichContent(
                clipData = clipData,
                clipboardTimestamp = timestamp,
                needsConfirmation = false
            )
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Rich clipboard content processing started with timestamp: $timestamp")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save clipboard content", e)
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun MainApp(
    onCheckClipboard: () -> Pair<ClipData, Long>?,
    onSaveClipboard: (ClipData, Long) -> Unit,
    getLastProcessed: () -> Pair<Long, String>,
    markProcessed: (Long?, String?) -> Unit,
    isClipboardTriggerEnabled: () -> Boolean
) {
    val navController = rememberNavController()
    var showClipboardDialog by remember { mutableStateOf(false) }
    var clipboardData by remember { mutableStateOf<ClipData?>(null) }
    var clipboardTimestamp by remember { mutableStateOf<Long?>(null) }
    var lastCheckedClipboard by remember { mutableStateOf<String?>(null) }
    // 初始化为持久化的上次处理记录
    LaunchedEffect(Unit) {
        val (ts, sig) = getLastProcessed()
        if (sig.isNotEmpty()) lastCheckedClipboard = sig
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

    // 请求必要的运行时权限
    val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.POST_NOTIFICATIONS
        )
    } else {
        listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    val permissionsState = rememberMultiplePermissionsState(permissions)
    var showPermissionRationale by remember { mutableStateOf(false) }

    // 权限请求
    LaunchedEffect(Unit) {
        if (!permissionsState.allPermissionsGranted) {
            // 检查是否需要显示权限说明
            val shouldShowRationale = permissions.any { permission ->
                when (permission) {
                    Manifest.permission.POST_NOTIFICATIONS ->
                        permissionsState.permissions.find { it.permission == permission }?.status == PermissionStatus.Denied(shouldShowRationale = true)
                    Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_EXTERNAL_STORAGE ->
                        permissionsState.permissions.find { it.permission == permission }?.status == PermissionStatus.Denied(shouldShowRationale = true)
                    else -> false
                }
            }

            if (shouldShowRationale) {
                showPermissionRationale = true
            } else {
                permissionsState.launchMultiplePermissionRequest()
            }
        }
    }

    // 监听应用前后台切换，在切换到前台时检查剪贴板
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // 应用切换到前台时，延迟一下再检查剪贴板，确保窗口获得焦点
                if (BuildConfig.DEBUG) {
                    Log.d(MAIN_APP_TAG, "App resumed, waiting for window focus before checking clipboard...")
                }
                kotlinx.coroutines.MainScope().launch {
                    kotlinx.coroutines.delay(MainActivity.WINDOW_FOCUS_DELAY_MS) // 等待确保窗口获得焦点

                    // 检查剪贴板触发功能是否启用
                    if (!isClipboardTriggerEnabled()) {
                        if (BuildConfig.DEBUG) {
                            Log.d(MAIN_APP_TAG, "Clipboard trigger is disabled, skipping clipboard check")
                        }
                        return@launch
                    }

                    if (BuildConfig.DEBUG) {
                        Log.d(MAIN_APP_TAG, "Now checking clipboard after delay...")
                    }
                    val clipboardResult = onCheckClipboard()
                    if (clipboardResult != null) {
                        val (clipData, timestamp) = clipboardResult
                        // 简单的内容去重：检查第一个文本项
                        val currentContent = if (clipData.itemCount > 0) {
                            clipData.getItemAt(0)?.text?.toString()
                        } else null
                        val signature = currentContent ?: "uri:" + (clipData.getItemAt(0)?.uri?.toString() ?: "")

                        if (signature != lastCheckedClipboard && !showClipboardDialog) {
                            if (BuildConfig.DEBUG) {
                                Log.d(MAIN_APP_TAG, "New clipboard content detected with timestamp: $timestamp")
                            }
                            clipboardData = clipData
                            clipboardTimestamp = timestamp
                            lastCheckedClipboard = signature
                            showClipboardDialog = true
                        } else {
                            if (BuildConfig.DEBUG) {
                                Log.d(MAIN_APP_TAG, "Clipboard content unchanged or dialog already showing")
                            }
                        }
                    }
                }
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    NavHost(
        navController = navController,
        startDestination = "note_list"
    ) {
        composable("note_list") {
            NoteListScreen(
                onNavigateToDetail = { noteId ->
                    navController.navigate("note_detail/$noteId")
                },
                onNavigateToSettings = {
                    navController.navigate("settings")
                }
            )
        }

        composable(
            route = "note_detail/{noteId}",
            arguments = listOf(
                navArgument("noteId") {
                    type = NavType.LongType
                    defaultValue = -1L
                }
            )
        ) { backStackEntry ->
            val noteId = backStackEntry.arguments?.getLong("noteId") ?: -1L
            NoteDetailScreen(
                noteId = noteId,
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        composable("settings") {
            SettingsScreen(
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
    }

    // 剪贴板确认对话框
    if (showClipboardDialog) {
        val currentClipboardData = clipboardData
        val currentClipboardTimestamp = clipboardTimestamp
        if (currentClipboardData != null && currentClipboardTimestamp != null) {
            ClipboardConfirmDialog(
                clipData = currentClipboardData,
                onConfirm = {
                    onSaveClipboard(currentClipboardData, currentClipboardTimestamp)
                    showClipboardDialog = false
                },
            onDismiss = {
                showClipboardDialog = false
            },
            onProcessed = {
                // 无论保存还是取消，都标记当前剪贴板为已处理
                markProcessed(currentClipboardTimestamp, lastCheckedClipboard)
            }
        )
        }
    }

    // 权限说明对话框
    if (showPermissionRationale) {
        PermissionRationaleDialog(
            onDismiss = {
                showPermissionRationale = false
            },
            onConfirm = {
                showPermissionRationale = false
                permissionsState.launchMultiplePermissionRequest()
            }
        )
    }
}

@Composable
fun ClipboardConfirmDialog(
    clipData: ClipData,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onProcessed: () -> Unit
) {
    val dimensions = AppDimensions.current
    val context = LocalContext.current

    // 分析剪贴板内容
    val textContent = StringBuilder()
    val imageUris = mutableListOf<android.net.Uri>()

    for (i in 0 until clipData.itemCount) {
        val item = clipData.getItemAt(i)
        when {
            item.text != null -> {
                val text = item.text.toString().trim()
                if (text.isNotEmpty()) {
                    if (textContent.isNotEmpty()) textContent.append("\n")
                    textContent.append(text)
                }
            }
            item.uri != null -> {
                // 收集图片URI
                imageUris.add(item.uri)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.main_clipboard_detected))
        },
        text = {
            Column {
                Text(stringResource(R.string.main_save_clipboard_question))
                Spacer(modifier = Modifier.height(dimensions.spaceSmall))

                // 内容类型提示已移除，直接显示内容预览

                Spacer(modifier = Modifier.height(dimensions.spaceSmall))

                // 显示文字内容预览
                if (textContent.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Text(
                            text = if (textContent.length > dimensions.clipboardPreviewTextLength) {
                                textContent.take(dimensions.clipboardPreviewTextLength).toString() + "..."
                            } else textContent.toString(),
                            modifier = Modifier.padding(dimensions.cardPadding),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                // 显示图片缩略图
                if (imageUris.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(modifier = Modifier.padding(dimensions.cardPadding)) {
                            if (textContent.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(dimensions.spaceSmall))
                            }

                            // 显示图片缩略图网格
                            val imagesToShow = imageUris.take(dimensions.clipboardMaxPreviewImages) // 最多显示图片

                            if (imagesToShow.size == 1) {
                                // 单张图片，显示大一些
                                Image(
                                    painter = rememberAsyncImagePainter(
                                        ImageRequest.Builder(context)
                                            .data(imagesToShow[0])
                                            .crossfade(true)
                                            .build()
                                    ),
                                    contentDescription = stringResource(R.string.main_clipboard_image),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(dimensions.clipboardSingleImageHeight)
                                        .clip(RoundedCornerShape(dimensions.clipboardImageCornerRadius)),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                // 多张图片，显示网格
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(dimensions.clipboardImageSpacing)
                                ) {
                                    imagesToShow.forEach { uri ->
                                        Image(
                                            painter = rememberAsyncImagePainter(
                                                ImageRequest.Builder(context)
                                                    .data(uri)
                                                    .crossfade(true)
                                                    .build()
                                            ),
                                            contentDescription = stringResource(R.string.main_clipboard_image),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(dimensions.clipboardGridImageHeight)
                                                .clip(RoundedCornerShape(dimensions.clipboardGridImageCornerRadius)),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                }
                                if (imageUris.size > dimensions.clipboardMaxPreviewImages) {
                                    Spacer(modifier = Modifier.height(dimensions.clipboardImageSpacing))
                                    Text(
                                        text = stringResource(R.string.main_more_images, imageUris.size - dimensions.clipboardMaxPreviewImages),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                // 标记已处理（保存）
                onProcessed()
            }) {
                Text(stringResource(R.string.main_save))
            }
        },
        dismissButton = {
            TextButton(onClick = {
                onDismiss()
                // 标记已处理（取消也视为已处理，避免重复弹）
                onProcessed()
            }) {
                Text(stringResource(R.string.main_cancel))
            }
        }
    )
}

@Composable
fun PermissionRationaleDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.permission_required_title)) },
        text = { Text(stringResource(R.string.permission_required_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.permission_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.permission_cancel))
            }
        }
    )
}