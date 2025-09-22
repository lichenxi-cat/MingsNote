package com.catli.mingsnote

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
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
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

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
                    markProcessed = { ts, sig -> settingsRepository.markClipboardProcessed(ts, sig) }
                )
            }
        }
    }


    private fun checkClipboardContent(): Pair<ClipData, Long>? {
        return try {
            Log.d("MainActivity", "=== Checking clipboard content ===")

            // 检查窗口是否有焦点 (Android 10+ 剪贴板访问限制)
            if (!hasWindowFocus()) {
                Log.d("MainActivity", "❌ Window does not have focus, cannot access clipboard")
                return null
            }

            val clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            Log.d("MainActivity", "ClipboardManager obtained: $clipboardManager")

            val clipData = clipboardManager.primaryClip
            Log.d("MainActivity", "Primary clip: $clipData")

            if (clipData != null) {
                Log.d("MainActivity", "ClipData is not null, itemCount: ${clipData.itemCount}")
                Log.d("MainActivity", "ClipData description: ${clipData.description}")

                if (clipData.itemCount > 0) {
                    // 获取剪贴板时间戳 (API 26+ 肯定支持)
                    val timestamp = clipData.description.timestamp
                    Log.d("MainActivity", "Timestamp: $timestamp")

                    // 打印第一个项目的内容
                    val firstItem = clipData.getItemAt(0)
                    Log.d("MainActivity", "First item: text=${firstItem?.text}, uri=${firstItem?.uri}")

                    Log.d("MainActivity", "✅ Found clipboard with ${clipData.itemCount} items, timestamp: $timestamp")
                    return Pair(clipData, timestamp)
                } else {
                    Log.d("MainActivity", "❌ ClipData itemCount is 0")
                }
            } else {
                Log.d("MainActivity", "❌ ClipData is null - this may be due to Android 10+ clipboard restrictions")
            }

            Log.d("MainActivity", "❌ No clipboard content found")
            null
        } catch (e: Exception) {
            Log.e("MainActivity", "❌ Failed to check clipboard", e)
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
            Log.d("MainActivity", "Rich clipboard content processing started with timestamp: $timestamp")
        } catch (e: Exception) {
            Log.e("MainActivity", "Failed to save clipboard content", e)
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun MainApp(
    onCheckClipboard: () -> Pair<ClipData, Long>?,
    onSaveClipboard: (ClipData, Long) -> Unit,
    getLastProcessed: () -> Pair<Long, String>,
    markProcessed: (Long?, String?) -> Unit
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

    // 权限请求
    LaunchedEffect(Unit) {
        if (!permissionsState.allPermissionsGranted) {
            permissionsState.launchMultiplePermissionRequest()
        }
    }

    // 监听应用前后台切换，在切换到前台时检查剪贴板
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // 应用切换到前台时，延迟一下再检查剪贴板，确保窗口获得焦点
                Log.d("MainActivity", "App resumed, waiting for window focus before checking clipboard...")
                kotlinx.coroutines.MainScope().launch {
                    kotlinx.coroutines.delay(500) // 等待500ms确保窗口获得焦点
                    Log.d("MainActivity", "Now checking clipboard after delay...")
                    val clipboardResult = onCheckClipboard()
                    if (clipboardResult != null) {
                        val (clipData, timestamp) = clipboardResult
                        // 简单的内容去重：检查第一个文本项
                        val currentContent = if (clipData.itemCount > 0) {
                            clipData.getItemAt(0)?.text?.toString()
                        } else null
                        val signature = currentContent ?: "uri:" + (clipData.getItemAt(0)?.uri?.toString() ?: "")

                        if (signature != lastCheckedClipboard && !showClipboardDialog) {
                            Log.d("MainActivity", "New clipboard content detected with timestamp: $timestamp")
                            clipboardData = clipData
                            clipboardTimestamp = timestamp
                            lastCheckedClipboard = signature
                            showClipboardDialog = true
                        } else {
                            Log.d("MainActivity", "Clipboard content unchanged or dialog already showing")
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
    if (showClipboardDialog && clipboardData != null && clipboardTimestamp != null) {
        ClipboardConfirmDialog(
            clipData = clipboardData!!,
            onConfirm = {
                onSaveClipboard(clipboardData!!, clipboardTimestamp!!)
                showClipboardDialog = false
            },
            onDismiss = {
                showClipboardDialog = false
            },
            onProcessed = {
                // 无论保存还是取消，都标记当前剪贴板为已处理
                markProcessed(clipboardTimestamp, lastCheckedClipboard)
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
            Text("发现剪贴板内容")
        },
        text = {
            Column {
                Text("是否将以下内容保存为笔记？")
                Spacer(modifier = Modifier.height(8.dp))

                // 内容类型提示已移除，直接显示内容预览

                Spacer(modifier = Modifier.height(8.dp))

                // 显示文字内容预览
                if (textContent.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Text(
                            text = if (textContent.length > 100) {
                                textContent.take(100).toString() + "..."
                            } else textContent.toString(),
                            modifier = Modifier.padding(12.dp),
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
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (textContent.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                            }

                            // 显示图片缩略图网格
                            val imagesToShow = imageUris.take(4) // 最多显示4张图片

                            if (imagesToShow.size == 1) {
                                // 单张图片，显示大一些
                                Image(
                                    painter = rememberAsyncImagePainter(
                                        ImageRequest.Builder(context)
                                            .data(imagesToShow[0])
                                            .crossfade(true)
                                            .build()
                                    ),
                                    contentDescription = "剪贴板图片",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(120.dp)
                                        .clip(RoundedCornerShape(8.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                // 多张图片，显示网格
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    imagesToShow.forEach { uri ->
                                        Image(
                                            painter = rememberAsyncImagePainter(
                                                ImageRequest.Builder(context)
                                                    .data(uri)
                                                    .crossfade(true)
                                                    .build()
                                            ),
                                            contentDescription = "剪贴板图片",
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(80.dp)
                                                .clip(RoundedCornerShape(4.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                }
                                if (imageUris.size > 4) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "还有 ${imageUris.size - 4} 张图片...",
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
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = {
                onDismiss()
                // 标记已处理（取消也视为已处理，避免重复弹）
                onProcessed()
            }) {
                Text("取消")
            }
        }
    )
}